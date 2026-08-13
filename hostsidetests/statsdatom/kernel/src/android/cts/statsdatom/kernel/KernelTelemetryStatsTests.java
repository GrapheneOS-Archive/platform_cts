/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.cts.statsdatom.kernel;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assume.assumeTrue;

import android.cts.statsdatom.lib.AtomTestUtils;
import android.cts.statsdatom.lib.ConfigUtils;
import android.cts.statsdatom.lib.DeviceUtils;
import android.cts.statsdatom.lib.ReportUtils;
import com.android.os.AtomsProto;
import com.android.os.kernel.CompactionDuration;
import com.android.os.kernel.DmabufRequestSizes;
import com.android.os.kernel.KernelExtensionAtoms;
import android.bpfprogs.flags.Flags;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.host.HostFlagsValueProvider;
import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;
import com.android.tradefed.util.RunUtil;
import com.google.protobuf.ExtensionRegistry;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
@RequiresFlagsEnabled(Flags.FLAG_LOAD_KERNEL_TELEMETRY_BPF)
public class KernelTelemetryStatsTests extends BaseHostJUnit4Test {
    @Rule
    public final CheckFlagsRule mCheckFlagsRule =
            HostFlagsValueProvider.createCheckFlagsRule(this::getDevice, this.getClass());

    private ExtensionRegistry mRegistry;

    @Before
    public void setUp() throws Exception {
        assumeTrue("Root is required to trigger /proc/sys/vm/compact_memory",
                getDevice().enableAdbRoot());

        mRegistry = ExtensionRegistry.newInstance();
        KernelExtensionAtoms.registerAllExtensions(mRegistry);
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        DeviceUtils.installStatsdTestApp(getDevice(), getBuild());

        // Disables client-side pushed atom filtering in libstatssocket and waits for the cache TTL
        // to expire, ensuring breadcrumb trigger atoms are not dropped by stale client caches.
        getDevice().executeShellCommand("cmd stats logging-control 0 --wait-for-cache-ttl");
        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);
    }

    @After
    public void tearDown() throws Exception {
        getDevice().executeShellCommand("cmd stats logging-control 1");
        ConfigUtils.removeConfig(getDevice());
        ReportUtils.clearReports(getDevice());
        DeviceUtils.uninstallStatsdTestApp(getDevice());
        getDevice().disableAdbRoot();
    }

    @Test
    public void testCompactionDurationDeterministicTrigger() throws Exception {
        // 1. Pull baseline compaction histogram buckets
        List<Integer> baselineBuckets = getCompactionBuckets();

        // 2. Deterministically trigger kernel memory compaction via sysfs
        getDevice().executeShellCommand("echo 1 > /proc/sys/vm/compact_memory");

        // 3. Pull new compaction histogram buckets
        List<Integer> newBuckets = getCompactionBuckets();

        assertThat(newBuckets).hasSize(baselineBuckets.size());

        // Condition 1: Verify every histogram bucket is monotonically non-decreasing
        for (int i = 0; i < newBuckets.size(); i++) {
            assertThat(newBuckets.get(i)).isAtLeast(baselineBuckets.get(i));
        }

        // Condition 2: Verify total compaction event count strictly increased
        assertThat(newBuckets).isNotEqualTo(baselineBuckets);
    }

    @Test
    public void testDmabufRequestSizesDeterministicTrigger() throws Exception {
        // 1. Pull baseline DMABUF size histogram buckets for "system" heap
        List<Integer> baselineBuckets = getDmabufBuckets("system");

        // 2. Deterministically trigger DMA-BUF allocations via screencap
        getDevice().executeShellCommand("screencap /dev/null");

        // 3. Pull new DMABUF size histogram buckets
        List<Integer> newBuckets = getDmabufBuckets("system");

        assertThat(newBuckets).hasSize(baselineBuckets.size());

        // Condition 1: Verify every histogram bucket is monotonically non-decreasing
        for (int i = 0; i < newBuckets.size(); i++) {
            assertThat(newBuckets.get(i)).isAtLeast(baselineBuckets.get(i));
        }

        // Condition 2: Verify total allocation count strictly increased
        assertThat(newBuckets).isNotEqualTo(baselineBuckets);
    }

    private List<Integer> getCompactionBuckets() throws Exception {
        List<CompactionDuration> stats = pullCompactionDuration();
        assertThat(stats).isNotEmpty();
        return stats.get(0).getDurationLog2BucketsMicrosList();
    }

    private List<CompactionDuration> pullCompactionDuration() throws Exception {
        ConfigUtils.uploadConfigForPulledAtom(
                getDevice(), DeviceUtils.STATSD_ATOM_TEST_PKG,
                KernelExtensionAtoms.COMPACTION_DURATION_FIELD_NUMBER);

        AtomTestUtils.sendAppBreadcrumbReportedAtom(getDevice());
        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);

        final List<AtomsProto.Atom> atoms =
                ReportUtils.getGaugeMetricAtoms(getDevice(), mRegistry, true);

        return atoms.stream()
                .filter(atom -> atom.hasExtension(KernelExtensionAtoms.compactionDuration))
                .map(atom -> atom.getExtension(KernelExtensionAtoms.compactionDuration))
                .collect(Collectors.toList());
    }

    private List<Integer> getDmabufBuckets(String targetHeapName) throws Exception {
        List<DmabufRequestSizes> stats = pullDmabufRequestSizes();
        assertThat(stats).isNotEmpty();
        for (DmabufRequestSizes entry : stats) {
            if (targetHeapName.equals(entry.getHeapName())) {
                return entry.getSizeLog2BucketsBytesList();
            }
        }
        throw new AssertionError("Heap " + targetHeapName + " not found in pulled DMA-BUF stats");
    }

    private List<DmabufRequestSizes> pullDmabufRequestSizes() throws Exception {
        ConfigUtils.uploadConfigForPulledAtom(
                getDevice(), DeviceUtils.STATSD_ATOM_TEST_PKG,
                KernelExtensionAtoms.DMABUF_REQUEST_SIZES_FIELD_NUMBER);

        AtomTestUtils.sendAppBreadcrumbReportedAtom(getDevice());
        RunUtil.getDefault().sleep(AtomTestUtils.WAIT_TIME_LONG);

        final List<AtomsProto.Atom> atoms =
                ReportUtils.getGaugeMetricAtoms(getDevice(), mRegistry, true);

        return atoms.stream()
                .filter(atom -> atom.hasExtension(KernelExtensionAtoms.dmabufRequestSizes))
                .map(atom -> atom.getExtension(KernelExtensionAtoms.dmabufRequestSizes))
                .collect(Collectors.toList());
    }
}

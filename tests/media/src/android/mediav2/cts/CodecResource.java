/*
 * Copyright (C) 2024 The Android Open Source Project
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

package android.mediav2.cts;


import android.media.MediaCodec;
import android.os.Build;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.test.filters.SdkSuppress;

import org.junit.Assert;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * This class encapsulates information about the availability of a generic media codec resource
 */
public class CodecResource {
    private final String mResourceId;
    private final long mCapacity;
    private long mAvailable;

    public CodecResource(String resourceId, long capacity, long available) {
        this.mResourceId = resourceId;
        this.mCapacity = capacity;
        this.mAvailable = available;
    }

    public String getResourceId() {
        return mResourceId;
    }

    public long getAvailable() {
        return mAvailable;
    }

    public void addAvailable(long amount) {
        this.mAvailable += amount;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof CodecResource)) return false;
        CodecResource that = (CodecResource) o;
        return (mResourceId.equals(that.mResourceId) && mCapacity == that.mCapacity
                && mAvailable == that.mAvailable);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mResourceId, mCapacity, mAvailable);
    }

    @NonNull
    @Override
    public String toString() {
        return String.format(Locale.getDefault(), "Resource id : %s, Capacity : %s, Available : %s",
                mResourceId,
                mCapacity == CodecResourceUtils.CAPACITY_UNKNOWN ? "UNKNOWN"
                                                                 : Long.toHexString(mCapacity),
                Long.toHexString(mAvailable));
    }

}

/**
 * This class provides utility functions for managing and comparing codec resources
 */
@SdkSuppress(minSdkVersion = Build.VERSION_CODES.BAKLAVA)
class CodecResourceUtils {
    public static final long CAPACITY_UNKNOWN = -1L;
    public static final int RESOURCE_EQ = 0;
    public static final int LHS_RESOURCE_GE = 1;
    public static final int RHS_RESOURCE_GE = 2;
    public static final int RESOURCE_COMPARISON_UNKNOWN = -1;
    public static List<String> RESOURCE_IDS_LIST = null;

    public enum CodecState {
        UNINITIALIZED,
        CONFIGURED,
        FLUSHED,
        RUNNING,
        EOS,
        STOPPED,
        RELEASED;

        public static String toString(CodecState state) {
            switch (state) {
                case UNINITIALIZED:
                    return "un-initialized";
                case CONFIGURED:
                    return "configured";
                case FLUSHED:
                    return "flushed";
                case RUNNING:
                    return "running";
                case EOS:
                    return "end of stream";
                case STOPPED:
                    return "stopped";
                case RELEASED:
                    return "released";
                default:
                    return "unknown state";
            }
        }
    }

    // Normalize store prefixes to "default" for cross-API consistency:
    // - getGloballyAvailableResources() -> always "default-<id>"
    // - getRequiredResources()          -> "default-<id>" or "default8-<id>" or "<token>-<id>"
    // Result: All IDs are converted to "default-<id>" for uniform handling.
    private static String normalizeResourceName(String name) {
        // resource name = "componentStoreName-id"
        return "default-" + name.split("-")[1];
    }

    public static void addResources(List<MediaCodec.InstanceResourceInfo> from,
            List<CodecResource> to, boolean addNewEntry) {
        Map<String, CodecResource> toMap = new HashMap<>();
        for (CodecResource resource : to) {
            toMap.put(resource.getResourceId(), resource);
        }

        for (MediaCodec.InstanceResourceInfo fromResource : from) {
            long amount = fromResource.getStaticCount();
            String resId = normalizeResourceName(fromResource.getName());
            CodecResource toResource = toMap.get(resId);
            if (toResource != null) {
                toResource.addAvailable(amount);
            } else if (addNewEntry) {
                CodecResource entry = new CodecResource(resId, CAPACITY_UNKNOWN, amount);
                to.add(entry);
                toMap.put(entry.getResourceId(), entry);
            }
        }
    }

    public static int compareResources(List<CodecResource> lhs, List<CodecResource> rhs,
            StringBuilder errorLogs) {
        if (errorLogs != null) {
            errorLogs.setLength(0); // reset logs for current comparison
        }
        if (lhs.size() != rhs.size()) {
            if (errorLogs != null) {
                errorLogs.append(String.format(Locale.getDefault(),
                        "resources list sizes %d, %d are not identical\n", lhs.size(), rhs.size()));
            }
            return RESOURCE_COMPARISON_UNKNOWN;
        }
        Map<String, CodecResource> lhsMap = new HashMap<>();
        Map<String, CodecResource> rhsMap = new HashMap<>();

        for (CodecResource resource : lhs) {
            lhsMap.put(resource.getResourceId(), resource);
        }
        for (CodecResource resource : rhs) {
            rhsMap.put(resource.getResourceId(), resource);
        }

        int equalCount = 0;
        int lhsGreaterCount = 0;
        int rhsGreaterCount = 0;

        Set<String> allResourceIds = new HashSet<>();
        allResourceIds.addAll(lhsMap.keySet());
        allResourceIds.addAll(rhsMap.keySet());

        for (String resourceId : allResourceIds) {
            CodecResource lhsResource = lhsMap.get(resourceId);
            CodecResource rhsResource = rhsMap.get(resourceId);
            if (lhsResource == null) {
                if (errorLogs != null) {
                    errorLogs.append("lhs resource : empty, rhs resource : ").append(rhsResource)
                            .append("\n");
                }
                return RESOURCE_COMPARISON_UNKNOWN;
            } else if (rhsResource == null) {
                if (errorLogs != null) {
                    errorLogs.append("lhs resource : ").append(lhsResource)
                            .append("rhs resource : empty").append("\n");
                }
                return RESOURCE_COMPARISON_UNKNOWN;
            } else if (lhsResource.getAvailable() == rhsResource.getAvailable()) {
                equalCount++;
            } else if (lhsResource.getAvailable() > rhsResource.getAvailable()) {
                lhsGreaterCount++;
            } else {
                rhsGreaterCount++;
            }
            if (errorLogs != null) {
                errorLogs.append("lhs resource : ").append(lhsResource).append(", rhs resource : ")
                        .append(rhsResource).append("\n");
            }
        }
        if (equalCount == lhs.size()) {
            return RESOURCE_EQ;
        } else if (lhsGreaterCount + equalCount == lhs.size()) {
            return LHS_RESOURCE_GE;
        } else if (rhsGreaterCount + equalCount == lhs.size()) {
            return RHS_RESOURCE_GE;
        } else {
            return RESOURCE_COMPARISON_UNKNOWN;
        }
    }

    public static List<CodecResource> getCurrentGlobalCodecResources() {
        List<CodecResource> currentGlobalResources = new ArrayList<>();
        List<MediaCodec.GlobalResourceInfo> globalResources =
                MediaCodec.getGloballyAvailableResources();
        for (MediaCodec.GlobalResourceInfo resource : globalResources) {
            CodecResource res = new CodecResource(resource.getName(), resource.getCapacity(),
                    resource.getAvailable());
            currentGlobalResources.add(res);
        }
        return currentGlobalResources;
    }

    public static List<CodecResource> getCodecRequiredResources(MediaCodec codec) {
        List<CodecResource> resources = new ArrayList<>();
        addResources(codec.getRequiredResources(), resources, true);
        // If a resource is not required for the operation of the current instance, then
        // getRequiredResources() list may not contain this resource item altogether. In that case
        // add a mock entry with requirement set to 0. This is helpful for comparison of required
        // resources across instances.
        if (RESOURCE_IDS_LIST == null) {
            // cache all the resource Ids available
            RESOURCE_IDS_LIST = new ArrayList<>();
            MediaCodec.getGloballyAvailableResources()
                    .forEach(res -> RESOURCE_IDS_LIST.add(res.getName()));
        }
        Set<String> existingIds =
                resources.stream().map(CodecResource::getResourceId).collect(Collectors.toSet());
        RESOURCE_IDS_LIST.stream()
                .filter(resId -> !existingIds.contains(resId))
                .map(resId -> new CodecResource(resId, CAPACITY_UNKNOWN, 0))
                .forEach(resources::add);
        return resources;
    }

    /**
     * This function computes the sum of current globally available resources and current active
     * codec instance(s) consumed resources and matches them with system's globally available
     * resources. The caller is responsible for passing all active media codec instances and
     * system's global media codec resources.
     *
     * @param codecsAndStates list of media codec instance and its state.
     * @param refResources    expected global resources
     * @param msg             diagnostics to print on failure
     */
    public static void validateGetCodecResources(List<Pair<MediaCodec, CodecState>> codecsAndStates,
            List<CodecResource> refResources, String msg) {
        boolean shouldThrowException = false;
        for (Pair<MediaCodec, CodecState> codecAndState : codecsAndStates) {
            boolean seenException;
            try {
                codecAndState.first.getRequiredResources();
                seenException = false;
            } catch (IllegalStateException ignored) {
                seenException = true;
            }
            shouldThrowException = (codecAndState.second == CodecState.UNINITIALIZED
                    || codecAndState.second == CodecState.STOPPED
                    || codecAndState.second == CodecState.RELEASED);
            Assert.assertEquals(msg, shouldThrowException, seenException);
        }
        List<CodecResource> currAvblResources = getCurrentGlobalCodecResources();
        StringBuilder logs = new StringBuilder();
        // add resources used by the codec(s) in executing state to the globally available resources
        for (Pair<MediaCodec, CodecState> codecAndState : codecsAndStates) {
            if (codecAndState.second == CodecState.FLUSHED
                    || codecAndState.second == CodecState.RUNNING
                    || codecAndState.second == CodecState.EOS) {
                List<MediaCodec.InstanceResourceInfo> instanceResources =
                        codecAndState.first.getRequiredResources();
                addResources(instanceResources, currAvblResources, false);
            }
        }
        int result = compareResources(refResources, currAvblResources, logs);
        Assert.assertEquals(logs.toString(), RESOURCE_EQ, result);
    }

    /**
     * Determines the maximum percentage of resource consumption across all resources.
     * <p>
     * This method compares the total available resources before usage to the remaining resources
     * afterward and calculates the percentage of each resource that has been consumed. It then
     * returns the highest observed consumption percentage among all resources.
     *
     * @param globalResources list of CodecResource representing the total available resources.
     * @param usedResources   list of CodecResource representing the remaining resources after
     *                        usage.
     * @return The highest percentage of resource consumption among all resources.
     */
    public static double computeConsumption(List<CodecResource> globalResources,
            List<CodecResource> usedResources) {
        Map<String, CodecResource> globalResourcesMap = new HashMap<>();
        Map<String, CodecResource> usedResourcesMap = new HashMap<>();

        for (CodecResource resource : globalResources) {
            globalResourcesMap.put(resource.getResourceId(), resource);
        }
        for (CodecResource resource : usedResources) {
            usedResourcesMap.put(resource.getResourceId(), resource);
        }

        double max = 0;
        for (Map.Entry<String, CodecResource> global : globalResourcesMap.entrySet()) {
            CodecResource used = usedResourcesMap.get(global.getKey());
            if (used != null) {
                double result = (double) (global.getValue().getAvailable() - used.getAvailable())
                        / global.getValue().getAvailable() * 100;
                max = Math.max(max, result);
            }
        }
        return max;
    }
}

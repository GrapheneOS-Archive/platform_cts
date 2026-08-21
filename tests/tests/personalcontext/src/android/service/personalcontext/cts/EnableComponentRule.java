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

package android.service.personalcontext.cts;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.compatibility.common.util.SystemUtil;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Rule to enable a component before a test is run and restore its state afterwards.
 *
 * <p>Rule waits for the ACTION_PACKAGE_CHANGED broadcast so that it does not happen mid-test and
 * cause the service to register and unregister the component's services.
 */
public final class EnableComponentRule implements TestRule {
    private static final String TAG = "EnableComponentRule";
    private static final long BROADCAST_TIMEOUT_MS = 2000;

    private final ComponentName mComponentName;

    public EnableComponentRule(ComponentName componentName) {
        mComponentName = Objects.requireNonNull(componentName);
    }

    private void setComponentEnabledSettingAndWait(
            Context context, PackageManager pm, int targetState) {
        if (pm.getComponentEnabledSetting(mComponentName) == targetState) {
            return;
        }

        final String packageName = mComponentName.getPackageName();
        final CompletableFuture<Void> broadcastFuture = new CompletableFuture<>();
        final BroadcastReceiver receiver =
                new BroadcastReceiver() {
                    @Override
                    public void onReceive(Context ctx, Intent intent) {
                        if (intent.getData() != null
                                && packageName.equals(intent.getData().getSchemeSpecificPart())) {
                            broadcastFuture.complete(null);
                        }
                    }
                };

        final IntentFilter filter = new IntentFilter(Intent.ACTION_PACKAGE_CHANGED);
        filter.addDataScheme("package");
        context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED);

        try {
            SystemUtil.runWithShellPermissionIdentity(
                    () ->
                            pm.setComponentEnabledSetting(
                                    mComponentName, targetState, PackageManager.DONT_KILL_APP));
            try {
                broadcastFuture.get(BROADCAST_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            } catch (Exception e) {
                Log.w(
                        TAG,
                        String.format(
                                "Error waiting for ACTION_PACKAGE_CHANGED for %s", packageName),
                        e);
            }
        } finally {
            context.unregisterReceiver(receiver);
        }
    }

    @Override
    public Statement apply(Statement base, Description description) {
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                final Context context =
                        InstrumentationRegistry.getInstrumentation().getTargetContext();
                final PackageManager pm = context.getPackageManager();
                final int original = pm.getComponentEnabledSetting(mComponentName);

                setComponentEnabledSettingAndWait(
                        context, pm, PackageManager.COMPONENT_ENABLED_STATE_ENABLED);
                try {
                    base.evaluate();
                } finally {
                    setComponentEnabledSettingAndWait(context, pm, original);
                }
            }
        };
    }
}

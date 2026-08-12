/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.server.wm;

import static org.junit.Assume.assumeTrue;

import android.app.DreamManager;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;

import com.android.compatibility.common.util.PollingCheck;
import com.android.compatibility.common.util.SystemUtil;

public class DreamCoordinator {
    private static final int SETTINGS_PROPAGATION_TIMEOUT_MS = 5000;
    private final DreamManager mDreamManager;
    private final Context mContext;

    private boolean mSetup;
    private boolean mDefaultDreamServiceEnabled;

    public DreamCoordinator(Context context) {
        mContext = context;
        mDreamManager = context.getSystemService(DreamManager.class);
    }

    public final ComponentName getDreamActivityName(ComponentName dream) {
        return new ComponentName(dream.getPackageName(),
                "android.service.dreams.DreamActivity");
    }

    /**
     * Sets up the system to show dreams. If system doesn't support dreams, returns {@code false}.
     */
    public void setup() {
        assumeTrue(mDreamManager.areDreamsSupported());

        SystemUtil.runWithShellPermissionIdentity(() -> {
            mDefaultDreamServiceEnabled = mDreamManager.isScreensaverEnabled();
            if (!mDefaultDreamServiceEnabled) {
                mDreamManager.setScreensaverEnabled(true);
            }
            mDreamManager.setSystemDreamComponent(null);
        });

        mSetup = true;
    }

    /**
     * Restores any settings changed by {@link #setup()}.
     */
    public void restoreDefaults() {
        // If we have not set up the coordinator, do not do anything.
        if (!mSetup) {
            return;
        }

        mSetup = false;

        SystemUtil.runWithShellPermissionIdentity(() -> {
            mDreamManager.setSystemDreamComponent(null);
            if (!mDefaultDreamServiceEnabled) {
                // Restore original disabled state if screensaver was disabled by default.
                mDreamManager.setScreensaverEnabled(false);
            }
        });
    }

    public void startDream() {
        SystemUtil.runWithShellPermissionIdentity(() -> mDreamManager.startDream());
    }

    public void stopDream() {
        SystemUtil.runWithShellPermissionIdentity(mDreamManager::stopDream);
    }

    public ComponentName setActiveDream(ComponentName dream) {
        SystemUtil.runWithShellPermissionIdentity(() -> mDreamManager.setActiveDream(dream));
        waitActiveDream(dream, SETTINGS_PROPAGATION_TIMEOUT_MS);
        return getDreamActivityName(dream);
    }

    public ComponentName setSystemDream(ComponentName dream) {
        SystemUtil.runWithShellPermissionIdentity(() ->
                mDreamManager.setSystemDreamComponent(dream));
        return dream == null ? null : getDreamActivityName(dream);
    }

    public void setDreamOverlay(ComponentName overlay) {
        SystemUtil.runWithShellPermissionIdentity(() -> mDreamManager.setDreamOverlay(overlay));
    }

    public boolean isDreaming() {
        return SystemUtil.runWithShellPermissionIdentity(mDreamManager::isDreaming);
    }

    public void waitForDreaming(long timeoutMs) {
        PollingCheck.waitFor(timeoutMs, () -> isDreaming(), "Device is not dreaming");
    }

    public void waitForNotDreaming(long timeoutMs) {
        PollingCheck.waitFor(timeoutMs, () -> !isDreaming(), "Device is dreaming");
    }

    private void waitActiveDream(ComponentName dream, int timeoutMs) {
        PollingCheck.waitFor(timeoutMs, () -> {
            final String setting = Settings.Secure.getString(mContext.getContentResolver(),
                    "screensaver_components");
            if (setting == null) {
                return false;
            }
            final String[] components = setting.split(",");
            if (components.length == 0) {
                return false;
            }
            final ComponentName activeDream = ComponentName.unflattenFromString(components[0]);
            return dream.equals(activeDream);
        });
    }
}

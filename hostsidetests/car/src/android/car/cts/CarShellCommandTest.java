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

package android.car.cts;

import static com.google.common.truth.Truth.assertWithMessage;
import static org.junit.Assume.assumeTrue;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;

import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(DeviceJUnit4ClassRunner.class)
public final class CarShellCommandTest extends CarHostJUnit4TestCase {

    private static final String[] DISALLOWED_COMMANDS = new String[] {
            "-h",
            "inject-vhal-event",
            "inject-error-event",
            "inject-continuous-events",
            "enable-uxr",
            "get-do-activities",
            "get-carpropertyconfig",
            "get-property-value",
            "set-property-value",
            "projection-tethering",
            "projection-stable-lohs-config",
            "projection-ui-mode",
            "set-audio-zone-for-uid",
            "start-fixed-activity-mode",
            "stop-fixed-activity-mode",
            "enable-feature",
            "disable-feature",
            "inject-custom-input",
            "check-fake-vhal",
            "emulate-driving-state",
            "get-driving-state",
            "set-rearview-camera-id",
            "get-rearview-camera-id",
            "set-camera-id",
            "get-camera-id",
            "enable-camera-service-type",
            "check-camera-service-type-enabled",
            "set-drivingsafety-region",
            "telemetry",
            "list-vhal-props",
            "get-vhal-backend",
            "set-process-group",
            "get-process-group",
            "set-process-profile",
            "gen-test-vendor-configs",
            "restore-vendor-configs",
            "get-current-ux-restrictions",
            "set-current-uxr-mode",
            "get-current-uxr-mode",
            "get-supported-uxr-modes",
            "get-uxr-config",
            "get-input-and-display-info",
            "add-input-descriptor-association-to-display-unique-id",
            "remove-input-descriptor-association",
            "set-occupant-zone-for-user",
            "reset-user-in-occupant-zone"
    };

    private static final String[] ALLOWED_COMMANDS = new String[] {
            "get-initial-user-info",
            "switch-user",
            "logout-user",
            "remove-user",
            "create-user",
            "get-user-auth-association",
            "set-user-auth-association",
            "set-start-bg-users-on-garage-mode",
            "get-display-by-user",
            "get-user-by-display",
            "assign-extra-display",
            "unassign-extra-display",
            "get-density-scale-factor",
            "set-density-scale-factor",
            "garage-mode",
            "resume",
            "suspend",
            "hibernate",
            "set-display-state",
            "set-display-brightness",
            "get-display-brightness",
            "power-off",
            "define-power-policy",
            "apply-power-policy",
            "remove-power-policy",
            "define-power-policy-group",
            "set-power-policy-group",
            "remove-power-policy-group",
            "apply-cts-verifier-power-off-policy",
            "apply-cts-verifier-power-on-policy",
            "silent-mode",
            "get-initial-user",
            "day-night-mode",
            "reset-selected-volume-context",
            "set-mute-car-volume-group",
            "set-group-volume",
            "set-audio-mirror",
            "unset-audio-mirror",
            "inject-key",
            "inject-motion",
            "inject-rotary",
            "watchdog-control-package-killable-state",
            "watchdog-io-set-3p-foreground-bytes",
            "watchdog-io-get-3p-foreground-bytes",
            "watchdog-control-health-check",
            "watchdog-resource-overuse-kill",
            "watchdog-inject-power-state",
            "control-component-enabled-state",
            "check-lock-is-secure",
            "test-echo-reverse-bytes",
            "get-target-car-version"
    };

    @Test
    public void testDisallowedCommandsInUserBuild() throws Exception {
        assumeTrue("Only applicable to user builds",
                "user".equals(getDevice().getProperty("ro.build.type")));

        waitForCarServiceReady();
        for (String cmd : DISALLOWED_COMMANDS) {
            String output = executeCommand("cmd car_service " + cmd);
            assertWithMessage("Command '%s' should be disallowed in user build", cmd)
                    .that(output).contains("requires non-user build");
        }
    }

    @Test
    public void testAllowedCommandsInUserBuild() throws Exception {
        waitForCarServiceReady();
        for (String cmd : ALLOWED_COMMANDS) {
            String output = executeCommand("cmd car_service " + cmd
                    + " --invalid-option-for-test");
            assertWithMessage("Command '%s' should not say 'requires non-user build'", cmd)
                    .that(output).doesNotContain("requires non-user build");
        }
    }
}

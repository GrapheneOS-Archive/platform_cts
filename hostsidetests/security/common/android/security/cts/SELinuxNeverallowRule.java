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

package android.security.cts;

import static android.security.cts.Asserts.assertUniqueIds;

import static org.junit.Assert.assertTrue;

import com.android.compatibility.common.util.PropertyUtil;
import com.android.tradefed.device.ITestDevice;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public record SELinuxNeverallowRule(
        String mText,
        boolean launchingWithROnly,
        boolean launchingWithSOnly,
        boolean compatiblePropertyOnly,
        boolean userOnly,
        boolean physicalDeviceOnly,
        boolean launchingWithVsr202604,
        int vendorApiLevel) {
    private static String[] sConditions = {
        "COMPATIBLE_PROPERTY_ONLY",
        "LAUNCHING_WITH_R_ONLY",
        "LAUNCHING_WITH_S_ONLY",
        "PHYSICAL_DEVICE_ONLY", // Equivalent of @RequiresDevice
        "LAUNCHING_WITH_VSR_202604_ONLY",
    };
    private static String sUserOnlyMarker = "SUPPRESSED_BY_USERDEBUG_OR_ENG";

    SELinuxNeverallowRule(String text, Map<String, Integer> conditions, int vendorApiLevel) {
        this(
                cleanupRule(text),
                (conditions.getOrDefault("LAUNCHING_WITH_R_ONLY", 0) > 0),
                (conditions.getOrDefault("LAUNCHING_WITH_S_ONLY", 0) > 0),
                (conditions.getOrDefault("COMPATIBLE_PROPERTY_ONLY", 0) > 0),
                (conditions.getOrDefault("USER_ONLY", 0) > 0),
                (conditions.getOrDefault("PHYSICAL_DEVICE_ONLY", 0) > 0),
                (conditions.getOrDefault("LAUNCHING_WITH_VSR_202604_ONLY", 0) > 0),
                vendorApiLevel);
    }

    private static String cleanupRule(String rule) {
        return rule.trim()
                .replaceAll(" +", " ")
                .replaceAll(" \\}", "\\}")
                .replaceAll("\\{ ", "\\{");
    }

    public String getStableId() {
        String id = mText.replaceFirst("^neverallow ", "").replaceAll("[^A-Za-z0-9_]", "_");
        // b/446175448: The test infrastructure can't support test names longer
        // than 512 bytes. Truncate beyond 512 bytes to leave space for the module
        // name, the class name, test name and any prefix in the test ID.
        int maxlen = 380;
        id = id.substring(0, Math.min(id.length(), maxlen));
        byte b = 0;
        b += (compatiblePropertyOnly ? 1 : 0) << 1;
        b += (launchingWithROnly ? 1 : 0) << 2;
        b += (launchingWithSOnly ? 1 : 0) << 3;
        b += (userOnly ? 1 : 0) << 4;
        b += (physicalDeviceOnly ? 1 : 0) << 5;
        id += String.format("%X", b);
        return id;
    }

    /**
     * Returns true if the neverallow assertion is compatible with the subject device.
     *
     * @param device The TradeFed test device to evaluate.
     * @return True if this neverallow assertion applies to the device, false if it should be
     *     skipped.
     */
    public boolean isCompatible(ITestDevice device) throws Exception {
        return isCompatible(
                PropertyUtil.getFirstApiLevel(device),
                PropertyUtil.getVsrApiLevel(device),
                PropertyUtil.propertyEquals(
                        device, "ro.actionable_compatible_property.enabled", "true"),
                PropertyUtil.propertyEquals(device, "ro.hardware.virtual_device", "1"),
                !PropertyUtil.propertyEquals(device, "ro.debuggable", "0"));
    }

    /**
     * Returns true if the neverallow assertion is compatible with the subject device's properties.
     *
     * @param firstApiLevel The first API level / shipping API level of the device.
     * @param vsrApiLevel The vendor API level of the device.
     * @param isCompatiblePropertyEnforced True if compatible properties are enforced on the device.
     * @param isVirtualDevice True if the device is a virtual/emulated device.
     * @param isDebuggable True if the target build is a debuggable userdebug/eng build.
     * @return True if this neverallow assertion applies to the device, false if it should be
     *     skipped.
     */
    public boolean isCompatible(
            int firstApiLevel,
            int vsrApiLevel,
            boolean isCompatiblePropertyEnforced,
            boolean isVirtualDevice,
            boolean isDebuggable) {
        if (launchingWithROnly && firstApiLevel <= 29) {
            return false;
        }
        if (launchingWithSOnly && firstApiLevel <= 30) {
            return false;
        }
        if (compatiblePropertyOnly && !isCompatiblePropertyEnforced) {
            return false;
        }
        if (physicalDeviceOnly && isVirtualDevice) {
            return false;
        }
        if (launchingWithVsr202604 && vsrApiLevel < 202604) {
            return false;
        }
        if (userOnly && isDebuggable) {
            return false;
        }
        return true;
    }

    public static List<SELinuxNeverallowRule> parsePolicy(String policy) throws Exception {
        return parsePolicy(policy, 0);
    }

    public static List<SELinuxNeverallowRule> parsePolicy(String policy, int vendorApiLevel)
            throws Exception {
        String patternConditions = Arrays.stream(sConditions)
                .flatMap(condition -> Stream.of("BEGIN_" + condition, "END_" + condition))
                .collect(Collectors.joining("|"));

        /* Uncomment conditions delimiter lines. */
        Pattern uncommentConditions =
                Pattern.compile(
                        "^\\s*#\\s*(" + patternConditions + "|" + sUserOnlyMarker + ").*$",
                        Pattern.MULTILINE);
        Matcher matcher = uncommentConditions.matcher(policy);
        policy = matcher.replaceAll("$1");

        /* Remove all comments. */
        Pattern comments = Pattern.compile("#.*?$", Pattern.MULTILINE);
        matcher = comments.matcher(policy);
        policy = matcher.replaceAll("");

        /* Use a pattern to match all the neverallow rules or a condition. */
        Pattern neverAllowPattern = Pattern.compile(
                "(neverallow\\s[^;]+?;|" + patternConditions + ")",
                Pattern.MULTILINE);

        Set<SELinuxNeverallowRule> rules = new LinkedHashSet();
        Map<String, Integer> conditions = new HashMap();

        matcher = neverAllowPattern.matcher(policy);
        while (matcher.find()) {
            String rule = matcher.group(1).replace("\n", " ");
            if (rule.startsWith("BEGIN_")) {
                String section = rule.substring(6);
                conditions.put(section, conditions.getOrDefault(section, 0) + 1);
            } else if (rule.startsWith("END_")) {
                String section = rule.substring(4);
                Integer v = conditions.getOrDefault(section, 0);
                assertTrue("Condition " + rule + " found without BEGIN", v > 0);
                conditions.put(section, v - 1);
            } else if (rule.startsWith("neverallow")) {
                if (rule.contains(sUserOnlyMarker)) {
                    rule = rule.replaceAll(sUserOnlyMarker, "");
                    conditions.put("USER_ONLY", 1);
                }
                rules.add(new SELinuxNeverallowRule(rule, conditions, vendorApiLevel));
                conditions.put("USER_ONLY", 0);
            } else {
                throw new Exception("Unknown rule: " + rule);
            }
        }

        for (Map.Entry<String, Integer> condition : conditions.entrySet()) {
            if (condition.getValue() != 0) {
                throw new Exception("End of input while inside " + condition.getKey() + " section");
            }
        }

        assertUniqueIds(rules);
        return new ArrayList(rules);
    }

    public void testNeverallowRule(File sepolicyAnalyze, File policyFile) throws Exception {
        /* run sepolicy-analyze neverallow check on policy file using given neverallow rules */
        ProcessBuilder pb = new ProcessBuilder(sepolicyAnalyze.getAbsolutePath(),
                policyFile.getAbsolutePath(), "neverallow", "-n",
                mText);
        pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
        pb.redirectErrorStream(true);
        Process p = pb.start();
        BufferedReader result = new BufferedReader(new InputStreamReader(p.getInputStream()));
        String line;
        StringBuilder errorString = new StringBuilder();
        while ((line = result.readLine()) != null) {
            errorString.append(line);
            errorString.append("\n");
        }
        p.waitFor();

        String errorMessage;

        if (vendorApiLevel > 0) {
            errorMessage =
                    "The following errors were encountered when validating the SELinux "
                            + "neverallow rule in "
                            + vendorApiLevel
                            + "_general_sepolicy.conf:\n"
                            + mText
                            + "\n"
                            + errorString;
        } else {
            errorMessage =
                    "The following errors were encountered when validating the SELinux "
                            + "neverallow rule:\n"
                            + mText
                            + "\n"
                            + errorString;
        }

        assertTrue(errorMessage, errorString.length() == 0);
    }
}

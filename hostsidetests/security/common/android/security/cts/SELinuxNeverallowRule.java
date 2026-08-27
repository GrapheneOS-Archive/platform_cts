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
import com.android.tradefed.device.DeviceNotAvailableException;
import com.android.tradefed.device.ITestDevice;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record SELinuxNeverallowRule(
        String mText,
        String mCilAttributes,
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
        this(text, null, conditions, vendorApiLevel);
    }

    SELinuxNeverallowRule(
            String text,
            String cilAttributes,
            Map<String, Integer> conditions,
            int vendorApiLevel) {
        this(
                cleanupRule(text),
                cilAttributes,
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
                .replaceAll("\\{ ", "\\{")
                .replaceAll(" \\)", "\\)")
                .replaceAll("\\( ", "\\(");
    }

    public String getStableId() {
        String id = mText.replaceFirst("^\\(?neverallow ", "").replaceAll("[^A-Za-z0-9_]", "_");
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

    private boolean isDeviceLaunchingWithR(ITestDevice device) throws Exception {
        return PropertyUtil.getFirstApiLevel(device) > 29;
    }

    private boolean isDeviceLaunchingWithS(ITestDevice device) throws Exception {
        return PropertyUtil.getFirstApiLevel(device) > 30;
    }

    private boolean isDeviceLaunchingWithVsr202604(ITestDevice device) throws Exception {
        return PropertyUtil.getVsrApiLevel(device) >= 202604;
    }

    private boolean isCompatiblePropertyEnforcedDevice(ITestDevice device) throws Exception {
        return PropertyUtil.propertyEquals(
                device, "ro.actionable_compatible_property.enabled", "true");
    }

    private boolean isVirtualDevice(ITestDevice device) throws DeviceNotAvailableException {
        return PropertyUtil.propertyEquals(device, "ro.hardware.virtual_device", "1");
    }

    private boolean isDebuggableBuild(ITestDevice device) throws DeviceNotAvailableException {
        return !PropertyUtil.propertyEquals(device, "ro.debuggable", "0");
    }

    public boolean isCompatible(ITestDevice device) throws Exception {
        if ((launchingWithROnly) && (!isDeviceLaunchingWithR(device))) {
            // This test applies only to devices launching with R or later but this device isn't one
            return false;
        }
        if ((launchingWithSOnly) && (!isDeviceLaunchingWithS(device))) {
            // This test applies only to devices launching with S or later but this device isn't one
            return false;
        }
        if ((compatiblePropertyOnly) && (!isCompatiblePropertyEnforcedDevice(device))) {
            // This test applies only to devices on which compatible property is enforced but this
            // device isn't one
            return false;
        }
        if (physicalDeviceOnly && isVirtualDevice(device)) {
            // This test applies to physical devices. Skip on virtual devices (e.g., Cuttlefish).
            return false;
        }
        if ((launchingWithVsr202604) && (!isDeviceLaunchingWithVsr202604(device))) {
            // This test applies only to devices launching with VSR 202604 or later, but this device
            // is not one.
            return false;
        }
        if (userOnly && isDebuggableBuild(device)) {
            // This test applies to non-debuggable builds only.
            // Skip on -userdebug, -eng, or forceDebuggable builds.
            return false;
        }
        return true;
    }

    public static List<SELinuxNeverallowRule> parsePolicy(String policy) throws Exception {
        return parsePolicy(policy, 0);
    }

    public static List<SELinuxNeverallowRule> parsePolicy(String policy, int vendorApiLevel)
            throws Exception {
        if (policy.contains("(neverallow") || policy.contains("(typeattribute")) {
            return parseCilPolicy(policy, vendorApiLevel);
        }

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

        Set<SELinuxNeverallowRule> rules = new LinkedHashSet<>();
        Map<String, Integer> conditions = new HashMap<>();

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
        return new ArrayList<>(rules);
    }

    /**
     * Parses a CIL formatted SELinux policy (e.g. cts_sepolicy.cil) to extract neverallow rules.
     *
     * @param policy the raw CIL policy string
     * @return a list of parsed {@link SELinuxNeverallowRule} instances
     */
    public static List<SELinuxNeverallowRule> parseCilPolicy(String policy) throws Exception {
        return parseCilPolicy(policy, 0);
    }

    /**
     * Parses a CIL formatted SELinux policy (e.g. cts_sepolicy.cil) to extract neverallow rules
     * with a specific vendor API level.
     *
     * <p>This method:
     * <ul>
     *   <li>Collects all synthetic type attribute declarations ({@code typeattribute}) and
     *       definition sets ({@code typeattributeset}) generated during CIL compilation.
     *   <li>Tracks condition scopes using sentinel {@code neverallow} rules ({@code
     *       cts_marker_begin_*} / {@code cts_marker_end_*}).
     *   <li>Extracts each {@code neverallow} rule and recursively resolves
     *       any synthetic {@code cts_typeattr_*} attribute dependencies referenced in the rule.
     *   <li>Constructs a self-contained temporary CIL snippet containing only the required
     *       attribute definitions and the rule, which is then bundled with the rule for validation
     *       by {@code secilcheck}.
     * </ul>
     *
     * @param policy the raw CIL policy string
     * @param vendorApiLevel the vendor API level (or 0 if platform/unspecified)
     * @return a list of parsed {@link SELinuxNeverallowRule} instances
     */
    public static List<SELinuxNeverallowRule> parseCilPolicy(String policy, int vendorApiLevel)
            throws Exception {

        /* Remove all comments. */
        Pattern comments = Pattern.compile(";.*?$", Pattern.MULTILINE);
        policy = comments.matcher(policy).replaceAll("");

        /* Extract S-expressions. */
        List<String> items = new ArrayList<>();
        int depth = 0;
        int sExprStart = -1;

        for (int i = 0; i < policy.length(); i++) {
            char c = policy.charAt(i);
            if (depth == 0) {
                if (c == '(') {
                    sExprStart = i;
                    depth = 1;
                }
            } else {
                if (c == '(') {
                    depth++;
                } else if (c == ')') {
                    depth--;
                    if (depth == 0) {
                        String sExpr =
                                policy.substring(sExprStart, i + 1).trim().replaceAll("\\s+", " ");
                        items.add(sExpr);
                        sExprStart = -1;
                    }
                }
            }
        }

        /* Pass 1: Collect attribute and type declarations and definitions */
        Map<String, String> attrDecls = new HashMap<>();
        Map<String, List<String>> attrSets = new HashMap<>();

        for (String item : items) {
            if (item.startsWith("(typeattribute ")) {
                String[] parts = item.split("\\s+");
                if (parts.length >= 2) {
                    String name = parts[1].replace(")", "");
                    attrDecls.put(name, item);
                }
            } else if (item.startsWith("(type ") && item.contains("cts_marker_user_only")) {
                String[] parts = item.split("\\s+");
                if (parts.length >= 2) {
                    String name = parts[1].replace(")", "");
                    attrDecls.put(name, item);
                }
            } else if (item.startsWith("(typeattributeset ")) {
                String[] parts = item.split("\\s+", 3);
                if (parts.length >= 2) {
                    String name = parts[1];
                    attrSets.computeIfAbsent(name, k -> new ArrayList<>()).add(item);
                }
            }
        }

        /* Pass 2: Extract neverallow rules and resolve attribute dependencies */
        Set<SELinuxNeverallowRule> rules = new LinkedHashSet<>();
        Map<String, Integer> conditions = new HashMap<>();

        for (String item : items) {
            if (item.startsWith("(neverallow cts_marker_begin_")) {
                Matcher m =
                        Pattern.compile("^\\(neverallow\\s+cts_marker_begin_([A-Za-z0-9_]+)")
                                .matcher(item);
                if (m.find()) {
                    String section = m.group(1).toUpperCase(Locale.ROOT);
                    conditions.put(section, conditions.getOrDefault(section, 0) + 1);
                }
            } else if (item.startsWith("(neverallow cts_marker_end_")) {
                Matcher m =
                        Pattern.compile("^\\(neverallow\\s+cts_marker_end_([A-Za-z0-9_]+)")
                                .matcher(item);
                if (m.find()) {
                    String section = m.group(1).toUpperCase(Locale.ROOT);
                    Integer v = conditions.getOrDefault(section, 0);
                    assertTrue("Condition " + section + " found without cts_marker_begin", v > 0);
                    conditions.put(section, v - 1);
                }
            } else if (item.startsWith("(neverallow ")) {
                String ruleText = item;

                Set<String> neededAttrs = new LinkedHashSet<>();
                Matcher tokenMatcher = Pattern.compile("[A-Za-z0-9_]+").matcher(item);
                while (tokenMatcher.find()) {
                    String token = tokenMatcher.group();
                    if (token.startsWith("cts_")) {
                        resolveCilAttributes(token, neededAttrs, attrDecls, attrSets);
                    }
                }

                if (neededAttrs.contains("cts_marker_user_only")
                        || item.contains("cts_marker_user_only")) {
                    conditions.put("USER_ONLY", 1);
                }

                StringBuilder cilAttributes = new StringBuilder();
                for (String attr : neededAttrs) {
                    if (attrDecls.containsKey(attr)) {
                        cilAttributes.append(attrDecls.get(attr)).append("\n");
                    }
                    List<String> sets = attrSets.get(attr);
                    if (sets != null) {
                        for (String setStmt : sets) {
                            cilAttributes.append(setStmt).append("\n");
                        }
                    }
                }

                rules.add(
                        new SELinuxNeverallowRule(
                                item, cilAttributes.toString(), conditions, vendorApiLevel));
                conditions.put("USER_ONLY", 0);
            }
        }

        for (Map.Entry<String, Integer> condition : conditions.entrySet()) {
            if (condition.getValue() != 0) {
                throw new Exception("End of input while inside " + condition.getKey() + " section");
            }
        }

        assertUniqueIds(rules);
        return new ArrayList<>(rules);
    }

    /**
     * Recursively resolves synthetic attributes ({@code cts_typeattr_*}) and marker types (e.g.
     * {@code cts_marker_user_only}) required by a neverallow rule.
     *
     * <p>Recursion is needed when attribute definitions reference other attributes or markers (e.g.
     * {@code (typeattributeset cts_typeattr_89 (and (domain) (not (cts_marker_user_only ...))))}).
     * Without recursion, missing declarations cause {@code secilcheck} AST resolution to fail and
     * embedded condition markers to be missed.
     */
    private static void resolveCilAttributes(
            String token,
            Set<String> neededAttrs,
            Map<String, String> attrDecls,
            Map<String, List<String>> attrSets) {
        if (neededAttrs.contains(token)) {
            return;
        }
        if (attrDecls.containsKey(token)) {
            neededAttrs.add(token);
            List<String> sets = attrSets.get(token);
            if (sets != null) {
                for (String s : sets) {
                    Matcher m = Pattern.compile("[A-Za-z0-9_]+").matcher(s);
                    while (m.find()) {
                        String sub = m.group();
                        if (!sub.equals(token) && sub.startsWith("cts_")) {
                            resolveCilAttributes(sub, neededAttrs, attrDecls, attrSets);
                        }
                    }
                }
            }
        }
    }

    public void testNeverallowRule(File tool, File policyFile) throws Exception {
        if (mCilAttributes != null) {
            testCilNeverallowRule(tool, policyFile);
        } else {
            testConfNeverallowRule(tool, policyFile);
        }
    }

    private void testCilNeverallowRule(File tool, File policyFile) throws Exception {
        /* run secilcheck neverallow check on policy file using given CIL rule snippet */
        File tempCil = File.createTempFile("neverallow_", ".cil");
        try {
            String snippet = mCilAttributes + mText;
            Files.writeString(tempCil.toPath(), snippet + "\n");

            ProcessBuilder pb =
                    new ProcessBuilder(
                            tool.getAbsolutePath(),
                            policyFile.getAbsolutePath(),
                            tempCil.getAbsolutePath());
            pb.redirectOutput(ProcessBuilder.Redirect.PIPE);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            BufferedReader result = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            StringBuilder outputString = new StringBuilder();
            while ((line = result.readLine()) != null) {
                outputString.append(line);
                outputString.append("\n");
            }
            int exitCode = p.waitFor();

            String errorMessage;
            if (vendorApiLevel > 0) {
                errorMessage =
                        "The following errors were encountered when validating the SELinux "
                                + "neverallow rule in "
                                + vendorApiLevel
                                + "_cts_sepolicy.cil:\n"
                                + snippet
                                + "\n"
                                + outputString;
            } else {
                errorMessage =
                        "The following errors were encountered when validating the SELinux "
                                + "neverallow rule:\n"
                                + snippet
                                + "\n"
                                + outputString;
            }

            assertTrue(errorMessage, exitCode == 0);
        } finally {
            tempCil.delete();
        }
    }

    private void testConfNeverallowRule(File tool, File policyFile) throws Exception {
        /* run sepolicy-analyze neverallow check on policy file using given neverallow rules */
        ProcessBuilder pb = new ProcessBuilder(tool.getAbsolutePath(),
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

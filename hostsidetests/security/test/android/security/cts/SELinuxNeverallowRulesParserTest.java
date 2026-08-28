/*
 * Copyright (C) 2023 The Android Open Source Project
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import com.android.tradefed.testtype.DeviceJUnit4ClassRunner;
import com.android.tradefed.testtype.junit4.BaseHostJUnit4Test;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(DeviceJUnit4ClassRunner.class)
public class SELinuxNeverallowRulesParserTest extends BaseHostJUnit4Test {

    @Test
    public void testParsingEmpty() throws Exception {
        String policy = "allow s t:c p;";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertTrue(rules.isEmpty());
    }

    @Test
    public void testParsingWithoutConditions() throws Exception {
        String policy = "# A comment, no big deal\n"
                + "neverallow d1 d2:c1 p;\n"
                + "neverallow d2 d3:c2 p2;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(2, rules.size());
        assertEquals("neverallow d1 d2:c1 p;", rules.get(0).mText());
        assertEquals(false, rules.get(0).launchingWithROnly());
        assertEquals(false, rules.get(0).launchingWithSOnly());
        assertEquals(false, rules.get(0).compatiblePropertyOnly());
        assertEquals("neverallow d2 d3:c2 p2;", rules.get(1).mText());
        assertEquals(false, rules.get(1).launchingWithROnly());
        assertEquals(false, rules.get(1).launchingWithSOnly());
        assertEquals(false, rules.get(1).compatiblePropertyOnly());
    }

    @Test
    public void testParsingMultiNeverallowOnOneLine() throws Exception {
        String policy = "# A comment\n"
                + "neverallow d1 d2:c1 p; neverallow d2 d3:c2 p2;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(2, rules.size());
    }

    @Test
    public void testParsingMultiLinesNeverallow() throws Exception {
        String policy = "# A comment\n"
                + "neverallow d1 {\n"
                + "  d2\n"
                + "  d3\n"
                + "}:file {\n"
                + "  p1\n"
                + "  p2\n"
                + "};\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(1, rules.size());
        assertEquals("neverallow d1 {d2 d3}:file {p1 p2};", rules.get(0).mText());
    }

    /**
     * Ensure policy which differs only by whitespace is collapsed into 1 rule.
     *
     * <p>A policy may have neverallow assertions which are identical except for whitespace
     * differences. An example of this is:
     *
     * <p>system/sepolicy/public/property.te
     *
     * <pre>
     *   system_vendor_config_prop(charger_config_prop)
     * </pre>
     *
     * which expands to:
     *
     * <pre>
     *   neverallow { domain -init -vendor_init } charger_config_prop:property_service set;
     * </pre>
     *
     * and system/sepolicy/private/charger_type.te which has
     *
     * <pre>
     *   # charger_config_prop: Only init and vendor_init is allowed to set it
     *   neverallow {
     *       domain
     *       -init
     *       -vendor_init
     *   } charger_config_prop:property_service set;
     * </pre>
     *
     * These are identical absent whitespace differences.
     */
    @Test
    public void testDuplicateNeverallowRules() throws Exception {
        String policy =
                "# expanded from system_vendor_config_prop(charger_config_prop)\n"
                        + "neverallow { domain -init -vendor_init }"
                        + " charger_config_prop:property_service set;\n"
                        + "# from private/charger_type.te\n"
                        + "# charger_config_prop: Only init and vendor_init is allowed to set it\n"
                        + "neverallow {\n"
                        + "    domain\n"
                        + "    -init\n"
                        + "    -vendor_init\n"
                        + "} charger_config_prop:property_service set;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(1, rules.size());
        assertEquals(
                "neverallow {domain -init -vendor_init} charger_config_prop:property_service"
                        + " set;",
                rules.get(0).mText());
    }

    @Test
    public void testParsingWithConditions() throws Exception {
        String policy =
                "# BEGIN_LAUNCHING_WITH_S_ONLY\n"
                        + "neverallow d1 d2:c1 p;\n"
                        + "# END_LAUNCHING_WITH_S_ONLY\n"
                        + "neverallow d2 d3:c2 p2;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(2, rules.size());
        assertEquals(true, rules.get(0).launchingWithSOnly());
        assertEquals(false, rules.get(1).launchingWithSOnly());
    }

    @Test
    public void testParsingWithConditionsAndComments() throws Exception {
        String policy =
                "# BEGIN_LAUNCHING_WITH_S_ONLY -- this marker is used by CTS -- do not modify\n"
                + "neverallow d1 d2:c1 p;\n"
                + "# END_LAUNCHING_WITH_S_ONLY -- another marker \n"
                + "neverallow d2 d3:c2 p2;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(2, rules.size());
        assertEquals(true, rules.get(0).launchingWithSOnly());
        assertEquals(false, rules.get(1).launchingWithSOnly());
    }

    @Test
    public void testParsingMissingConditions() throws Exception {
        String policy = "# BEGIN_LAUNCHING_WITH_S_ONLY\n"
                + "neverallow d1 d2:c1 p;\n";
        assertThrows(Exception.class, () -> SELinuxNeverallowRule.parsePolicy(policy));
    }

    @Test
    public void testParsingWithUserOnlyMarker() throws Exception {
        String policy = "neverallow d1 d2:c1 p;\n"
                + "neverallow { d2 \n"
                + "# SUPPRESSED_BY_USERDEBUG_OR_ENG -- this marker is used by CTS\n"
                + "d5 }\n"
                + "d3:c2 p2;\n"
                + "neverallow d6 d7:c3 p3;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(3, rules.size());
        assertEquals(false, rules.get(0).userOnly());
        assertEquals(true, rules.get(1).userOnly());
        assertEquals(false, rules.get(2).userOnly());
    }

    @Test
    public void testStableIdNotTheSame() throws Exception {
        String policy =
                "# A comment, no big deal\n"
                        + "neverallow d1 d2:c1 p;\n"
                        + "neverallow d2 d3:c2 p2;\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parsePolicy(policy);
        assertEquals(2, rules.size());
        assertFalse(rules.get(0).getStableId().equals(rules.get(1).getStableId()));
    }

    @Test
    public void testStableIdReorder() throws Exception {
        String policy1 =
                "# A comment, no big deal\n"
                        + "neverallow d1 d2:c1 p;\n"
                        + "neverallow d2 d3:c2 p2;\n";
        String policy2 =
                "# A comment, no big deal\n"
                        + "neverallow d2 d3:c2 p2;\n"
                        + "neverallow d1 d2:c1 p;\n";
        List<SELinuxNeverallowRule> rules1 = SELinuxNeverallowRule.parsePolicy(policy1);
        List<SELinuxNeverallowRule> rules2 = SELinuxNeverallowRule.parsePolicy(policy2);
        assertEquals(2, rules1.size());
        assertEquals(2, rules2.size());
        assertEquals(rules1.get(0).getStableId(), rules2.get(1).getStableId());
        assertEquals(rules1.get(1).getStableId(), rules2.get(0).getStableId());
    }

    @Test
    public void testStableIdMoveComment() throws Exception {
        String policy1 =
                "neverallow d1 d2:c1 p;\n"
                        + "# A comment, no big deal\n"
                        + "neverallow d2 d3:c2 p2;\n";
        String policy2 =
                "# A comment, no big deal\n"
                        + "neverallow d2 d3:c2 p2;\n"
                        + "neverallow d1 d2:c1 p;\n";
        List<SELinuxNeverallowRule> rules1 = SELinuxNeverallowRule.parsePolicy(policy1);
        List<SELinuxNeverallowRule> rules2 = SELinuxNeverallowRule.parsePolicy(policy2);
        assertEquals(2, rules1.size());
        assertEquals(2, rules2.size());
        assertEquals(rules1.get(0).getStableId(), rules2.get(1).getStableId());
        assertEquals(rules1.get(1).getStableId(), rules2.get(0).getStableId());
    }

    @Test
    public void testCilParsingEmpty() throws Exception {
        String policy = "(allow s t (c (p)))";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertTrue(rules.isEmpty());
    }

    @Test
    public void testCilParsingWithoutConditions() throws Exception {
        String policy =
                "; A comment, no big deal\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow d2 d3 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(2, rules.size());
        assertEquals("(neverallow d1 d2 (c1 (p)))", rules.get(0).mText());
        assertEquals(false, rules.get(0).launchingWithROnly());
        assertEquals(false, rules.get(0).launchingWithSOnly());
        assertEquals(false, rules.get(0).compatiblePropertyOnly());
        assertEquals("(neverallow d2 d3 (c2 (p2)))", rules.get(1).mText());
        assertEquals(false, rules.get(1).launchingWithROnly());
        assertEquals(false, rules.get(1).launchingWithSOnly());
        assertEquals(false, rules.get(1).compatiblePropertyOnly());
    }

    @Test
    public void testCilParsingWithCtsAttributes() throws Exception {
        String policy =
                "; Attribute declarations and definitions\n"
                        + "(typeattribute cts_typeattr_1)\n"
                        + "(typeattributeset cts_typeattr_1 (and (domain) (not (init))))\n"
                        + "(typeattribute unreferenced_attr)\n"
                        + "(typeattributeset unreferenced_attr (other_type))\n"
                        + "(neverallow cts_typeattr_1 d2 (c1 (p)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(1, rules.size());
        assertEquals("(neverallow cts_typeattr_1 d2 (c1 (p)))", rules.get(0).mText());
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_1)"));
        assertTrue(
                rules.get(0)
                        .mCilAttributes()
                        .contains("(typeattributeset cts_typeattr_1 (and (domain) (not (init))))"));
        assertFalse(rules.get(0).mCilAttributes().contains("unreferenced_attr"));
        assertFalse(rules.get(0).mCilAttributes().contains("(neverallow"));
    }

    @Test
    public void testCilParsingNestedAttributes() throws Exception {
        String policy =
                "(typeattribute cts_typeattr_1)\n"
                        + "(typeattributeset cts_typeattr_1 (and (domain) (not (init))))\n"
                        + "(typeattribute cts_typeattr_2)\n"
                        + "(typeattributeset cts_typeattr_2 (and (cts_typeattr_1) (not"
                        + " (vendor_init))))\n"
                        + "(neverallow cts_typeattr_2 d2 (c1 (p)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(1, rules.size());
        assertEquals("(neverallow cts_typeattr_2 d2 (c1 (p)))", rules.get(0).mText());
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_1)"));
        assertTrue(
                rules.get(0)
                        .mCilAttributes()
                        .contains("(typeattributeset cts_typeattr_1 (and (domain) (not (init))))"));
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_2)"));
        assertTrue(
                rules.get(0)
                        .mCilAttributes()
                        .contains(
                                "(typeattributeset cts_typeattr_2 (and (cts_typeattr_1) (not"
                                        + " (vendor_init))))"));
        assertFalse(rules.get(0).mCilAttributes().contains("(neverallow"));
    }

    @Test
    public void testCilStableIdNotTheSame() throws Exception {
        String policy =
                "; A comment\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow d2 d3 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(2, rules.size());
        assertFalse(rules.get(0).getStableId().equals(rules.get(1).getStableId()));
    }

    @Test
    public void testCilParsingWithSentinelRules() throws Exception {
        String policy =
                "(neverallow cts_marker_begin_launching_with_s_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow cts_marker_end_launching_with_s_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow d2 d3 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(2, rules.size());
        assertEquals("(neverallow d1 d2 (c1 (p)))", rules.get(0).mText());
        assertTrue(rules.get(0).launchingWithSOnly());
        assertEquals("(neverallow d2 d3 (c2 (p2)))", rules.get(1).mText());
        assertFalse(rules.get(1).launchingWithSOnly());
    }

    @Test
    public void testCilParsingWithNestedSentinelRules() throws Exception {
        String policy =
                "(neverallow cts_marker_begin_compatible_property_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow cts_marker_begin_launching_with_r_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow cts_marker_end_launching_with_r_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow d2 d3 (c2 (p2)))\n"
                        + "(neverallow cts_marker_end_compatible_property_only"
                        + " cts_marker (process (fork)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(2, rules.size());
        assertEquals("(neverallow d1 d2 (c1 (p)))", rules.get(0).mText());
        assertTrue(rules.get(0).compatiblePropertyOnly());
        assertTrue(rules.get(0).launchingWithROnly());
        assertEquals("(neverallow d2 d3 (c2 (p2)))", rules.get(1).mText());
        assertTrue(rules.get(1).compatiblePropertyOnly());
        assertFalse(rules.get(1).launchingWithROnly());
    }

    @Test
    public void testCilParsingWithInlinedUserOnlyMarker() throws Exception {
        String policy =
                "(typeattribute cts_marker_user_only)\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow (and (domain) (not (cts_marker_user_only))) d2 (c1 (p)))\n"
                        + "(neverallow d3 d4 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(3, rules.size());
        assertFalse(rules.get(0).userOnly());
        assertTrue(rules.get(1).userOnly());
        assertTrue(rules.get(1).mCilAttributes().contains("(typeattribute cts_marker_user_only)"));
        assertFalse(rules.get(2).userOnly());
    }

    @Test
    public void testCilParsingWithInlinedUserOnlyMarkerWithoutParens() throws Exception {
        String policy =
                "(typeattribute cts_marker_user_only)\n"
                        + "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow (and (domain) (not cts_marker_user_only)) d2 (c1 (p)))\n"
                        + "(neverallow d3 d4 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(3, rules.size());
        assertEquals(
                "(neverallow (and (domain) (not cts_marker_user_only)) d2 (c1 (p)))",
                rules.get(1).mText());
        assertFalse(rules.get(0).userOnly());
        assertTrue(rules.get(1).userOnly());
        assertTrue(rules.get(1).mCilAttributes().contains("(typeattribute cts_marker_user_only)"));
        assertFalse(rules.get(2).userOnly());
    }

    @Test
    public void testCilParsingWithAttributeUserOnlyMarker() throws Exception {
        String policy =
                "(typeattribute cts_marker_user_only)\n"
                        + "(typeattribute cts_typeattr_1)\n"
                        + "(typeattributeset cts_typeattr_1 (and (domain) (not"
                        + " (cts_marker_user_only))))\n"
                        + "(neverallow cts_typeattr_1 d2 (c1 (p)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(1, rules.size());
        assertTrue(rules.get(0).userOnly());
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_marker_user_only)"));
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_1)"));
    }

    @Test
    public void testCilParsingWithAttributeUserOnlyMarkerWithoutParens() throws Exception {
        String policy =
                "(typeattribute cts_marker_user_only)\n"
                    + "(neverallow d1 d2 (c1 (p)))\n"
                    + "(typeattribute cts_typeattr_1)\n"
                    + "(typeattributeset cts_typeattr_1 (and (domain) (not"
                    + " cts_marker_user_only)))\n"
                    + "(neverallow cts_typeattr_1 d2 (c1 (p)))\n"
                    + "(neverallow d3 d4 (c2 (p2)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(3, rules.size());
        assertFalse(rules.get(0).userOnly());
        assertTrue(rules.get(1).userOnly());
        assertTrue(rules.get(1).mCilAttributes().contains("(typeattribute cts_marker_user_only)"));
        assertTrue(rules.get(1).mCilAttributes().contains("(typeattribute cts_typeattr_1)"));
        assertTrue(
                rules.get(1)
                        .mCilAttributes()
                        .contains(
                                "(typeattributeset cts_typeattr_1 (and (domain) (not"
                                        + " cts_marker_user_only)))"));
        assertFalse(rules.get(2).userOnly());
    }

    @Test
    public void testCilParsingNestedAttributeUserOnlyMarker() throws Exception {
        String policy =
                "(typeattribute cts_marker_user_only)\n"
                    + "(typeattribute cts_typeattr_1)\n"
                    + "(typeattributeset cts_typeattr_1 (and (domain) (not"
                    + " cts_marker_user_only)))\n"
                    + "(typeattribute cts_typeattr_2)\n"
                    + "(typeattributeset cts_typeattr_2 (and (cts_typeattr_1) (not"
                    + " (vendor_init))))\n"
                    + "(neverallow cts_typeattr_2 d2 (c1 (p)))\n";
        List<SELinuxNeverallowRule> rules = SELinuxNeverallowRule.parseCilPolicy(policy);
        assertEquals(1, rules.size());
        assertTrue(rules.get(0).userOnly());
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_marker_user_only)"));
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_1)"));
        assertTrue(rules.get(0).mCilAttributes().contains("(typeattribute cts_typeattr_2)"));
    }

    @Test
    public void testCilParsingMissingEndSentinel() throws Exception {
        String policy =
                "(neverallow cts_marker_begin_launching_with_s_only"
                        + " cts_marker (process (fork)))\n"
                        + "(neverallow d1 d2 (c1 (p)))\n";
        assertThrows(Exception.class, () -> SELinuxNeverallowRule.parseCilPolicy(policy));
    }

    @Test
    public void testCilParsingMissingBeginSentinel() throws Exception {
        String policy =
                "(neverallow d1 d2 (c1 (p)))\n"
                        + "(neverallow cts_marker_end_launching_with_s_only"
                        + " cts_marker (process (fork)))\n";
        assertThrows(Throwable.class, () -> SELinuxNeverallowRule.parseCilPolicy(policy));
    }
}

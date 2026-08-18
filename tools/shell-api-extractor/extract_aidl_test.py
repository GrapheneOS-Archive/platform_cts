#!/usr/bin/env python3
# Copyright (C) 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

import unittest
import tempfile
import os
import shutil
from extract_aidl import (
    parse_aidl_interfaces,
    to_jvm_type,
    get_jvm_descriptor,
    analyze_manager_class,
    find_aidl_and_java_files,
    format_jvm_class,
    strip_comments,
    extract_block,
    strip_type_annotations,
    split_by_comma,
    resolve_base_fqn
)

class ExtractAidlTest(unittest.TestCase):

    def setUp(self):
        self.test_dir = tempfile.mkdtemp()

    def tearDown(self):
        shutil.rmtree(self.test_dir)

    def test_parse_aidl_interfaces(self):
        aidl_path = os.path.join(self.test_dir, "ITestService.aidl")
        with open(aidl_path, "w") as f:
            f.write("""
package android.net;

interface ITestService {
    Network getActiveNetwork();
    void doSomething(int flags);
}
""")
        aidl_interfaces, simple_to_fqns = parse_aidl_interfaces([aidl_path])
        self.assertIn("android.net.ITestService", aidl_interfaces)
        methods = aidl_interfaces["android.net.ITestService"]["methods"]
        sigs = {m["signature"] for m in methods}
        self.assertEqual(sigs, {"getActiveNetwork()", "doSomething(int)"})
        self.assertIn("ITestService", simple_to_fqns)
        self.assertEqual(simple_to_fqns["ITestService"], ["android.net.ITestService"])

    def test_to_jvm_type_and_descriptor(self):
        self.assertEqual(to_jvm_type("int", "android.net", []), "I")
        self.assertEqual(to_jvm_type("String[]", "android.net", []), "[Ljava/lang/String;")
        self.assertEqual(to_jvm_type("UUID", "android.net", ["import java.util.UUID;"]), "Ljava/util/UUID;")
        self.assertEqual(format_jvm_class("android.view.WindowManager.LayoutParams"), "android/view/WindowManager$LayoutParams")

        desc = get_jvm_descriptor(
            "Network",
            "@NonNull UUID id, int flags",
            "android.net",
            ["import java.util.UUID;", "import android.net.Network;"]
        )
        self.assertEqual(desc, "(Ljava/util/UUID;I)Landroid/net/Network;")

    def test_analyze_manager_class(self):
        aidl_path = os.path.join(self.test_dir, "ITestService.aidl")
        with open(aidl_path, "w") as f:
            f.write("""
package android.net;
interface ITestService {
    Network getActiveNetwork();
    void doSomething(int flags);
    void updateConfig(in Network network, in List<String> options);
}
""")
        manager_path = os.path.join(self.test_dir, "TestManager.java")
        with open(manager_path, "w") as f:
            f.write("""
package android.net;
import android.net.ITestService;
import android.net.Network;
import java.util.List;

public class TestManager {
    private final ITestService mService;
    public TestManager(ITestService service) {
        mService = service;
    }
    public Network getActiveNetwork() {
        return mService.getActiveNetwork();
    }
    public void doSomething(int flags) {
        mService.doSomething(flags);
    }
    public void updateConfig(Network network, List<String> options) {
        mService.updateConfig(network, options);
    }
}
""")
        aidl_interfaces, simple_to_fqns = parse_aidl_interfaces([aidl_path])
        aidl_map = {}
        analyze_manager_class(manager_path, aidl_interfaces, simple_to_fqns, aidl_map)

        self.assertIn("android.net", aidl_map)
        self.assertIn("ITestService", aidl_map["android.net"])
        self.assertIn("getActiveNetwork()", aidl_map["android.net"]["ITestService"])
        mapping = aidl_map["android.net"]["ITestService"]["getActiveNetwork()"]
        self.assertEqual(mapping, {
            "method": "getActiveNetwork",
            "parameters": [],
            "mapped_api": {
                "package": "android.net",
                "class": "TestManager",
                "method": "getActiveNetwork",
                "parameters": []
            },
            "is_public": True
        })

        self.assertIn("doSomething(int)", aidl_map["android.net"]["ITestService"])
        mapping2 = aidl_map["android.net"]["ITestService"]["doSomething(int)"]
        self.assertEqual(mapping2, {
            "method": "doSomething",
            "parameters": ["int"],
            "mapped_api": {
                "package": "android.net",
                "class": "TestManager",
                "method": "doSomething",
                "parameters": ["int"]
            },
            "is_public": True
        })

        self.assertIn("updateConfig(android.net.Network, java.util.List<java.lang.String>)", aidl_map["android.net"]["ITestService"])
        mapping3 = aidl_map["android.net"]["ITestService"]["updateConfig(android.net.Network, java.util.List<java.lang.String>)"]
        self.assertEqual(mapping3, {
            "method": "updateConfig",
            "parameters": ["android.net.Network", "java.util.List<java.lang.String>"],
            "mapped_api": {
                "package": "android.net",
                "class": "TestManager",
                "method": "updateConfig",
                "parameters": ["android.net.Network", "java.util.List<java.lang.String>"]
            },
            "is_public": True
        })

    def test_find_aidl_and_java_files(self):
        sub_dir = os.path.join(self.test_dir, "subdir")
        os.makedirs(sub_dir)
        out_dir = os.path.join(self.test_dir, "out")
        os.makedirs(out_dir)

        f1 = os.path.join(sub_dir, "IExample.aidl")
        f2 = os.path.join(sub_dir, "ExampleManager.java")
        f3 = os.path.join(out_dir, "Ignored.aidl")
        for p in [f1, f2, f3]:
            open(p, "w").close()

        aidl_files, java_files = find_aidl_and_java_files(self.test_dir)
        self.assertIn(f1, aidl_files)
        self.assertNotIn(f3, aidl_files)
        self.assertIn(f2, java_files)

    def test_overloaded_methods(self):
        aidl_path = os.path.join(self.test_dir, "IOverloadService.aidl")
        with open(aidl_path, "w") as f:
            f.write("""
package android.net;
interface IOverloadService {
    void process();
    void process(int mode);
}
""")
        manager_path = os.path.join(self.test_dir, "OverloadManager.java")
        with open(manager_path, "w") as f:
            f.write("""
package android.net;
import android.net.IOverloadService;

public class OverloadManager {
    private final IOverloadService mService;
    public OverloadManager(IOverloadService service) {
        mService = service;
    }
    public void process() {
        mService.process();
    }
    public void process(int mode) {
        mService.process(mode);
    }
}
""")
        aidl_interfaces, simple_to_fqns = parse_aidl_interfaces([aidl_path])
        aidl_map = {}
        analyze_manager_class(manager_path, aidl_interfaces, simple_to_fqns, aidl_map)

        self.assertIn("android.net", aidl_map)
        self.assertIn("IOverloadService", aidl_map["android.net"])
        self.assertIn("process()", aidl_map["android.net"]["IOverloadService"])
        self.assertIn("process(int)", aidl_map["android.net"]["IOverloadService"])
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process()"]["method"], "process")
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process()"]["mapped_api"]["method"], "process")
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process(int)"]["method"], "process")
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process(int)"]["parameters"], ["int"])
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process(int)"]["mapped_api"]["method"], "process")
        self.assertEqual(aidl_map["android.net"]["IOverloadService"]["process(int)"]["mapped_api"]["parameters"], ["int"])

    def test_strip_comments(self):
        raw = """
        // Single line comment
        void method1(); // trailing comment
        /* Multi-line
           comment */
        void method2();
        """
        cleaned = strip_comments(raw)
        self.assertNotIn("Single line comment", cleaned)
        self.assertNotIn("trailing comment", cleaned)
        self.assertNotIn("Multi-line", cleaned)
        self.assertIn("void method1();", cleaned)
        self.assertIn("void method2();", cleaned)

    def test_analyze_manager_class_with_comments(self):
        aidl_path = os.path.join(self.test_dir, "ICommentService.aidl")
        with open(aidl_path, "w") as f:
            f.write("""
package android.net;
interface ICommentService {
    void realMethod();
    void commentedMethod();
}
""")
        manager_path = os.path.join(self.test_dir, "CommentManager.java")
        with open(manager_path, "w") as f:
            f.write("""
package android.net;
import android.net.ICommentService;

public class CommentManager {
    private final ICommentService mService;
    public CommentManager(ICommentService service) {
        mService = service;
    }
    public void realMethod() {
        // mService.commentedMethod();
        /* mService.commentedMethod(); */
        mService.realMethod();
    }
}
""")
        aidl_interfaces, simple_to_fqns = parse_aidl_interfaces([aidl_path])
        aidl_map = {}
        analyze_manager_class(manager_path, aidl_interfaces, simple_to_fqns, aidl_map)

        self.assertIn("android.net", aidl_map)
        self.assertIn("ICommentService", aidl_map["android.net"])
        self.assertIn("realMethod()", aidl_map["android.net"]["ICommentService"])
        self.assertNotIn("commentedMethod()", aidl_map["android.net"]["ICommentService"])

    def test_extract_block(self):
        content = "class Foo { int a; void b() { int x; } } int c;"
        block = extract_block(content, 0)
        self.assertEqual(block, " int a; void b() { int x; } ")
        self.assertIsNone(extract_block("no braces here", 0))

    def test_strip_type_annotations(self):
        self.assertEqual(strip_type_annotations("@NonNull final String"), "String")
        self.assertEqual(strip_type_annotations("@Nullable in List<String>"), "List<String>")
        self.assertEqual(strip_type_annotations("out byte[]"), "byte[]")
        self.assertEqual(strip_type_annotations("int"), "int")

    def test_split_by_comma(self):
        self.assertEqual(split_by_comma("int a, String b, List<Map<String, Object>> c"),
                         ["int a", "String b", "List<Map<String, Object>> c"])
        self.assertEqual(split_by_comma(""), [])
        self.assertEqual(split_by_comma("int[] a, Foo(1, 2) b"),
                         ["int[] a", "Foo(1, 2) b"])

    def test_resolve_base_fqn(self):
        self.assertEqual(resolve_base_fqn("String", "android.net", []), "java.lang.String")
        self.assertEqual(resolve_base_fqn("List", "android.net", []), "java.util.List")
        self.assertEqual(resolve_base_fqn("Network", "android.net", []), "android.net.Network")
        self.assertEqual(resolve_base_fqn("UUID", "android.net", ["import java.util.UUID;"]), "java.util.UUID")
        self.assertEqual(resolve_base_fqn("android.net.Network", "android.net", []), "android.net.Network")

if __name__ == "__main__":
    unittest.main()

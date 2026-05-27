/*
 * Copyright (C) 2017 The Android Open Source Project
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

package android.inputmethodservice.cts.common.test;


/**
 * Abstraction of test information on device.
 */
public final class TestInfo {

    public final String testPackage;
    public final String testClass;
    public final String testMethod;

    public TestInfo(String testPackage, String testClass, String testMethod) {
        this.testPackage = testPackage;
        this.testClass = testClass;
        this.testMethod = testMethod;
    }
}

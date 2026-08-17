/**
 * Copyright (c) 2026, The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package android.personalcontext.cts.testapp;

import android.content.ComponentName;
import android.personalcontext.cts.testapp.ITestAppComponentListener;
import android.personalcontext.cts.testapp.ITestAppEventListener;

/**
 * Controller API for the test app harness.
 */
interface ITestAppController {
    void disableAllComponents();
    void registerComponent(in ComponentName componentName, in ITestAppComponentListener listener);
    void enableRegisteredComponents();

    List<ComponentName> getRefiners();
    List<ComponentName> getUnderstanders();
    List<ComponentName> getRenderers();

    void flush();
    void killProcess();

    /**
     * Sets the registration response code to be returned by the consent intro activity.
     */
    void setRegistrationResponseCode(int responseCode);

    /**
     * Gets the registration response code configured for the consent intro activity.
     */
    int getRegistrationResponseCode();

    void registerEventListener(in ITestAppEventListener listener);
    void unregisterEventListener(in ITestAppEventListener listener);
    void publishEvent(int eventType);
}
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
package android.security.cts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assume.assumeNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.pm.ApplicationInfo;
import android.content.pm.ComponentInfo;
import android.content.pm.PackageManager;
import android.platform.test.annotations.AsbSecurityTest;

import androidx.test.runner.AndroidJUnit4;

import com.android.sts.common.util.StsExtraBusinessLogicTestCase;

import org.junit.Test;
import org.junit.runner.RunWith;

/**
 * STS Test to verify that ComponentInfo.loadDescription does not allow excessively long descriptions.
 */
@RunWith(AndroidJUnit4.class)
public class ComponentInfoSecurityTest extends StsExtraBusinessLogicTestCase {

    private static final String PACKAGE_NAME = "android.content.cts";
    private ComponentInfo mComponentInfo;

    /**
     * Verifies that loadDescription truncates the description string to a safe maximum length
     * when the provided resource exceeds it.
     */
    @Test
    @AsbSecurityTest(cveBugId = 492093013)
    public void testLoadDescription_overSafeLength_getsTrimmed() {
        mComponentInfo = new ComponentInfo();
        mComponentInfo.applicationInfo = new ApplicationInfo();
        mComponentInfo.packageName = PACKAGE_NAME;
        mComponentInfo.descriptionRes = 1234;

        // MAX_SAFE_DESCRIPTION_LENGTH for DeviceAdmin descriptions is 1024
        String tooLongDescription = "a".repeat(2048);
        String expectedDescription = "a".repeat(1024);

        // Mock the PackageManager to return a description longer than the maximum allowed length.
        final PackageManager mockedPackageManager = mock(PackageManager.class);
        when(mockedPackageManager.getText(eq(PACKAGE_NAME), eq(1234), any(ApplicationInfo.class)))
                .thenReturn(tooLongDescription);

        CharSequence loadedDescription = mComponentInfo.loadDescription(mockedPackageManager);
        assumeNotNull(loadedDescription);

        assertEquals(expectedDescription, loadedDescription.toString());
    }
}

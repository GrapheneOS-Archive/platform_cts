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

package android.server.wm.draganddrop;

import static android.server.wm.ShellCommandHelper.executeShellCommand;

import static org.junit.Assume.assumeFalse;

import android.platform.test.annotations.Presubmit;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.android.compatibility.common.util.UserHelper;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.runner.RunWith;

/** Build/Install/Run: atest CtsWindowManagerDeviceDragAndDrop:DragDropCompatTest */
@Presubmit
@RunWith(AndroidJUnit4.class)
public class DragDropCompatTest extends DragDropTest {
    static final String TAG = "DragDropCompatTest";
    static final String PACKAGE_NAME = "android.server.wm.cts";

    @BeforeClass
    public static void setUpClass() throws Exception {
        executeShellCommand("am compat enable --no-kill DOWNSCALED " + PACKAGE_NAME);
        executeShellCommand("am compat enable --no-kill DOWNSCALE_50 " + PACKAGE_NAME);
    }

    @AfterClass
    public static void tearDownClass() throws Exception {
        executeShellCommand("am compat disable --no-kill DOWNSCALED " + PACKAGE_NAME);
        executeShellCommand("am compat disable --no-kill DOWNSCALE_50 " + PACKAGE_NAME);
    }

    @Before
    @Override
    public void setUp() throws Exception {
        assumeFalse(
                "Drag and Drop is blocked for visible background users",
                new UserHelper().isVisibleBackgroundUser());

        mInvCompatScale = 1 / 0.5f;
        super.setUp();
    }

    @After
    public void tearDown() throws Exception {
        super.tearDown();
        mInvCompatScale = 1.0f;
    }
}

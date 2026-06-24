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

package com.android.compatibility.common.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.os.Bundle;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.Description;
import org.junit.runner.RunWith;
import org.junit.runner.notification.Failure;

/** Tests for {@link WarningAnnotationDeviceListener}. */
@RunWith(AndroidJUnit4.class)
public class WarningAnnotationDeviceListenerTest {

    private int mLastStatus;
    private Bundle mLastBundle;

    private WarningAnnotationDeviceListener mListener;

    @Before
    public void setUp() {
        mLastStatus = -1;
        mLastBundle = null;
        mListener =
                new WarningAnnotationDeviceListener() {
                    @Override
                    public void sendStatus(int status, Bundle results) {
                        mLastStatus = status;
                        mLastBundle = results;
                    }
                };
    }

    /** Dummy annotated method. */
    @SuppressWarnings("unused")
    @WarningForApproval(category = "unittest")
    private void annotatedMethod() {}

    /** Dummy non-annotated method. */
    @SuppressWarnings("unused")
    private void nonAnnotatedMethod() {}

    /** Dummy class with class-level annotation. */
    @WarningForApproval(category = "class-level")
    private static class ClassAnnotatedTest {
        /** Dummy method. */
        @SuppressWarnings("unused")
        private void method() {}
    }

    @Test
    public void testCollectsAnnotation() throws Exception {
        Description description =
                Description.createTestDescription(
                        WarningAnnotationDeviceListenerTest.class,
                        "annotatedMethod",
                        WarningAnnotationDeviceListenerTest.class
                                .getDeclaredMethod("annotatedMethod")
                                .getAnnotations());

        mListener.testFailure(new Failure(description, new Exception("fail")));

        assertEquals("Status code should be 2 (INST_STATUS_IN_PROGRESS)", 2, mLastStatus);
        assertNotNull("Bundle should not be null", mLastBundle);
        assertEquals(
                "unittest",
                mLastBundle.getString(WarningAnnotationDeviceListener.WARNING_METRIC_KEY));
    }

    @Test
    public void testDoesNotCollectWhenNoAnnotation() throws Exception {
        Description description =
                Description.createTestDescription(
                        WarningAnnotationDeviceListenerTest.class,
                        "nonAnnotatedMethod",
                        WarningAnnotationDeviceListenerTest.class
                                .getDeclaredMethod("nonAnnotatedMethod")
                                .getAnnotations());

        mListener.testFailure(new Failure(description, new Exception("fail")));

        assertEquals("Status code should be unmodified", -1, mLastStatus);
        assertNull("Bundle should be null", mLastBundle);
    }

    @Test
    public void testCollectsClassAnnotation() throws Exception {
        Description description =
                Description.createTestDescription(
                        ClassAnnotatedTest.class,
                        "method",
                        ClassAnnotatedTest.class.getDeclaredMethod("method").getAnnotations());

        mListener.testFailure(new Failure(description, new Exception("fail")));

        assertEquals("Status code should be 2 (INST_STATUS_IN_PROGRESS)", 2, mLastStatus);
        assertNotNull("Bundle should not be null", mLastBundle);
        assertEquals(
                "class-level",
                mLastBundle.getString(WarningAnnotationDeviceListener.WARNING_METRIC_KEY));
    }

    @Test
    public void testDoesNotCollectWhenTestPasses() throws Exception {
        Description description =
                Description.createTestDescription(
                        WarningAnnotationDeviceListenerTest.class,
                        "annotatedMethod",
                        WarningAnnotationDeviceListenerTest.class
                                .getDeclaredMethod("annotatedMethod")
                                .getAnnotations());

        // Simulate test finish without failure
        mListener.testFinished(description);

        assertEquals("Status code should be unmodified", -1, mLastStatus);
        assertNull("Bundle should be null", mLastBundle);
    }
}

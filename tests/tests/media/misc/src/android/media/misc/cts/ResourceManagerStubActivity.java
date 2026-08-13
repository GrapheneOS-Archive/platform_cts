/*
 * Copyright 2015 The Android Open Source Project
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
package android.media.misc.cts;

import static org.junit.Assume.assumeTrue;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import junit.framework.Assert;

public class ResourceManagerStubActivity extends Activity {
    // Define all the error codes specific to this test case here
    // Test case was skipped as there aren't any supported decoder(s).
    public static final int RESULT_CODE_NO_DECODER = Activity.RESULT_FIRST_USER + 1;
    // Test case was skipped as there aren't any supported encoder(s).
    public static final int RESULT_CODE_NO_ENCODER = Activity.RESULT_FIRST_USER + 2;
    // Test case was skipped as the device doesn't have any camera available for recording.
    public static final int RESULT_CODE_NO_CAMERA = Activity.RESULT_FIRST_USER + 3;

    // The max concurrent codec instances.
    private static final int MAX_INSTANCES = 32;
    // Reduce the max concurrent codec instances on Low Ram Devices
    // to 8 to avoid getting into low memory issues.
    private static final int LOW_RAM_DEVICE_MAX_INSTANCES = 8;

    private static final String TAG = "ResourceManagerStubActivity";
    private final Object mFinishEvent = new Object();
    private int[] mRequestCodes = {0, 1};
    private int[] mResults = {RESULT_CANCELED, RESULT_CANCELED};
    private int mNumResults = 0;
    private int mType1 = ResourceManagerTestActivityBase.TYPE_NONSECURE;
    private int mType2 = ResourceManagerTestActivityBase.TYPE_NONSECURE;
    private boolean mWaitForReclaim = true;
    private boolean mStartedOnlyOneActivity = false;

    private static final String ERROR_INSUFFICIENT_RESOURCES =
            "* Please check if the omx component is returning OMX_ErrorInsufficientResources " +
            "properly when the codec failure is due to insufficient resource.\n";
    private static final String ERROR_SUPPORTS_MULTIPLE_SECURE_CODECS =
            "* Please check if this platform supports multiple concurrent secure codec " +
            "instances. If not, please add below setting in /etc/media_codecs.xml in order " +
            "to pass the test:\n" +
            "    <Settings>\n" +
            "       <Setting name=\"supports-multiple-secure-codecs\" value=\"false\" />\n" +
            "    </Settings>\n";
    private static final String ERROR_SUPPORTS_SECURE_WITH_NON_SECURE_CODEC =
            "* Please check if this platform supports co-exist of secure and non-secure codec. " +
            "If not, please add below setting in /etc/media_codecs.xml in order to pass the " +
            "test:\n" +
            "    <Settings>\n" +
            "       <Setting name=\"supports-secure-with-non-secure-codec\" value=\"false\" />\n" +
            "    </Settings>\n";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        Log.d(TAG, "Activity " + requestCode + " finished with resultCode " + resultCode);
        mResults[requestCode] = resultCode;
        if (++mNumResults == mResults.length || mStartedOnlyOneActivity) {
            synchronized (mFinishEvent) {
                mFinishEvent.notify();
            }
        }
    }

    private void processActivityResults() {
        boolean result = true;
        for (int i = 0; result && i < mResults.length; ++i) {
            switch (mResults[i]) {
                case RESULT_OK:
                    // Activity completed successfully.
                    break;
                case RESULT_CODE_NO_DECODER:
                    assumeTrue("Test case was skipped as there aren't any supported decoder(s).",
                            false);
                    break;
                case RESULT_CODE_NO_ENCODER:
                    assumeTrue("Test case was skipped as there aren't any supported encoder(s).",
                            false);
                    break;
                case RESULT_CODE_NO_CAMERA:
                    assumeTrue("Test case was skipped as the device doesn't have any "
                            + "camera available for recording.", false);
                    break;
                default:
                    Log.e(TAG, "Result from activity " + i + " is a fail.");
                    result = false;
                    break;
            }
        }

        if (!result) {
            String failMessage = "The potential reasons for the failure:\n";
            StringBuilder reasons = new StringBuilder();
            reasons.append(ERROR_INSUFFICIENT_RESOURCES);
            if (mType1 != mType2) {
                reasons.append(ERROR_SUPPORTS_SECURE_WITH_NON_SECURE_CODEC);
            }
            if (mType1 == ResourceManagerTestActivityBase.TYPE_MIX
                    && mType2 == ResourceManagerTestActivityBase.TYPE_SECURE) {
                reasons.append(ERROR_SUPPORTS_MULTIPLE_SECURE_CODECS);
            }
            Assert.assertTrue(failMessage + reasons.toString(), result);
        }
    }

    private void waitForActivitiesToComplete() throws InterruptedException {
        // Wait for all the activities to complete.
        synchronized (mFinishEvent) {
            while (mNumResults < mResults.length) {
                mFinishEvent.wait();
            }
        }
    }

    private void waitForOneActivityToComplete() throws InterruptedException {
        // Wait for one activity to complete.
        synchronized (mFinishEvent) {
            while (mNumResults != 1) {
                mFinishEvent.wait();
            }
        }
    }

    private void runShellCommand(String command) {
        Log.d(TAG, "Running shell command: " + command);
        try {
            ParcelFileDescriptor pfd =
                    InstrumentationRegistry.getInstrumentation()
                            .getUiAutomation()
                            .executeShellCommand(command);
            // Wait for the command to finish by reading its output
            try (java.io.InputStream is = new java.io.FileInputStream(pfd.getFileDescriptor())) {
                byte[] buf = new byte[1024];
                while (is.read(buf) != -1) {
                    // consume the stream
                }
            }
            pfd.close();
        } catch (Exception e) {
            Log.e(TAG, "Failed to run shell command: " + command, e);
        }
    }

    /**
     * Tests resource reclamation when a background activity's process is frozen. Note:
     * ResourceManagerTestActivity1 moves itself to the background by calling moveTaskToBack(true)
     * during onCreate().
     */
    public void testReclaimResourceForFrozenBackgroundApp(int type1, int type2)
            throws InterruptedException {
        mType1 = type1;
        mType2 = type2;
        mWaitForReclaim = true;
        Thread thread =
                new Thread() {
                    @Override
                    public void run() {
                        try {
                            Context context = getApplicationContext();
                            Intent intent = new Intent(context, ResourceManagerTestActivity1.class);
                            intent.putExtra("test-type", mType1);
                            intent.putExtra("wait-for-reclaim", mWaitForReclaim);
                            intent.putExtra("changing-app-state-to-frozen", true);
                            mStartedOnlyOneActivity = true;
                            Log.d(TAG, "Starting ResourceManagerTestActivity1");
                            startActivityForResult(intent, mRequestCodes[0]);
                            Thread.sleep(
                                    5000); // wait for process to launch and allocate all codecs.

                            // Freeze Activity1's process
                            Log.d(TAG, "Freezing ResourceManagerTestActivity1's process");
                            runShellCommand(
                                    "am freeze android.media.misc.cts:mediaCodecTestProcess1");

                            Thread.sleep(
                                    5000); // Keep the test process in frozen state for 5 seconds

                            // Unfreeze Activity1's process to let it receive the reclaim callback
                            Log.d(TAG, "Unfreezing ResourceManagerTestActivity1's process");
                            runShellCommand(
                                    "am unfreeze android.media.misc.cts:mediaCodecTestProcess1");

                            // Pull StubActivity back to the foreground to receive the buffered
                            // result
                            Log.d(
                                    TAG,
                                    "Bringing ResourceManagerStubActivity back to the foreground");
                            Intent resumeIntent =
                                    new Intent(context, ResourceManagerStubActivity.class);
                            resumeIntent.addFlags(
                                    Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                                            | Intent.FLAG_ACTIVITY_NEW_TASK);
                            startActivity(resumeIntent);

                            waitForOneActivityToComplete();

                        } catch (Exception e) {
                            Log.d(
                                    TAG,
                                    "testReclaimResourceForFrozenBackgroundApp got exception "
                                            + e.toString());
                        }
                    }
                };
        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        // Since we have started one activity, set the other activity code to success.
        mResults[1] = RESULT_OK;
        processActivityResults();
    }

    /**
     * Tests resource reclamation when a foreground activity's process is frozen. Note:
     * ResourceManagerTestActivity2 remains in the foreground (running its test logic in onResume()
     * without moving task to back).
     */
    public void testReclaimResourceForFrozenForegroundApp(int type1, int type2)
            throws InterruptedException {
        mType1 = type1;
        mType2 = type2;
        mWaitForReclaim = true;
        Thread thread =
                new Thread() {
                    @Override
                    public void run() {
                        try {
                            Context context = getApplicationContext();
                            Intent intent = new Intent(context, ResourceManagerTestActivity2.class);
                            intent.putExtra("test-type", mType1);
                            intent.putExtra("wait-for-reclaim", mWaitForReclaim);
                            intent.putExtra("changing-app-state-to-frozen", true);
                            mStartedOnlyOneActivity = true;
                            Log.d(TAG, "Starting ResourceManagerTestActivity2");
                            startActivityForResult(intent, mRequestCodes[0]);
                            Thread.sleep(
                                    5000); // wait for process to launch and allocate all codecs.

                            // Freeze Activity2's process
                            Log.d(TAG, "Freezing ResourceManagerTestActivity2's process");
                            runShellCommand(
                                    "am freeze android.media.misc.cts:mediaCodecTestProcess2");

                            Thread.sleep(
                                    5000); // Keep the test process in frozen state for 5 seconds

                            // Unfreeze Activity2's process to let it receive the reclaim callback
                            Log.d(TAG, "Unfreezing ResourceManagerTestActivity2's process");
                            runShellCommand(
                                    "am unfreeze android.media.misc.cts:mediaCodecTestProcess2");

                            waitForOneActivityToComplete();
                        } catch (Exception e) {
                            Log.d(
                                    TAG,
                                    "testReclaimResourceForFrozenForegroundApp got exception "
                                            + e.toString());
                        }
                    }
                };
        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        // Since we have started one activity, set the other activity code to success.
        mResults[1] = RESULT_OK;
        processActivityResults();
    }

    public void testReclaimResource(int type1, int type2, boolean highResolutionForActivity1,
            boolean highResolutionForActivity2) throws InterruptedException {
        mType1 = type1;
        mType2 = type2;
        if (type1 != ResourceManagerTestActivityBase.TYPE_MIX && type1 != type2) {
            // in this case, activity2 may not need to reclaim codec from activity1.
            mWaitForReclaim = false;
        } else {
            mWaitForReclaim = true;
        }
        Thread thread = new Thread() {
            @Override
            public void run() {
                try {
                    Context context = getApplicationContext();
                    Intent intent1 = new Intent(context, ResourceManagerTestActivity1.class);
                    intent1.putExtra("test-type", mType1);
                    intent1.putExtra("wait-for-reclaim", mWaitForReclaim);
                    intent1.putExtra("high-resolution", highResolutionForActivity1);
                    startActivityForResult(intent1, mRequestCodes[0]);
                    Thread.sleep(5000);  // wait for process to launch and allocate all codecs.

                    Intent intent2 = new Intent(context, ResourceManagerTestActivity2.class);
                    intent2.putExtra("test-type", mType2);
                    intent2.putExtra("high-resolution", highResolutionForActivity2);
                    if (!highResolutionForActivity2) {
                        // If the codec is to configure at lower resolution,
                        // we should be able to create MAX_INSTANCES even on low ram devices.
                        // This will override the value from getMaxCodecInstances().
                        intent2.putExtra("max-codec-instances", MAX_INSTANCES);
                    }
                    startActivityForResult(intent2, mRequestCodes[1]);

                    waitForActivitiesToComplete();
                } catch (Exception e) {
                    Log.d(TAG, "testReclaimResource got exception " + e.toString());
                }
            }
        };
        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        processActivityResults();
    }

    public void testVideoCodecReclaim(boolean highResolution, String mimeType)
            throws InterruptedException {
        Thread thread = new Thread() {
            @Override
            public void run() {
                try {
                    Context context = getApplicationContext();

                    // Start the transcoding activity first.
                    Log.d(TAG, "Starting ResourceManagerCodecActivity");
                    Intent decoders = new Intent(context, ResourceManagerCodecActivity.class);
                    decoders.putExtra("high-resolution", highResolution);
                    decoders.putExtra("mime", mimeType);
                    startActivityForResult(decoders, mRequestCodes[0]);
                    // wait for ResourceManagerCodecActivity to launch and allocate all codecs.
                    Thread.sleep(5000);

                    Log.d(TAG, "Starting ResourceManagerRecorderActivity");
                    // Start the Camera Recording next.
                    Intent recorder = new Intent(context, ResourceManagerRecorderActivity.class);
                    recorder.putExtra("high-resolution", highResolution);
                    recorder.putExtra("mime", mimeType);
                    startActivityForResult(recorder, mRequestCodes[1]);

                    waitForActivitiesToComplete();
                } catch (Exception e) {
                    Log.d(TAG, "testVideoCodecReclaim got exception " + e.toString());
                }
            }
        };

        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        processActivityResults();
    }

    public void doTestReclaimResource(String codecName, String mimeType, int width, int height)
            throws InterruptedException {
        mWaitForReclaim = true;
        Thread thread = new Thread() {
            @Override
            public void run() {
                try {
                    Context context = getApplicationContext();
                    Intent intent1 = new Intent(context, ResourceManagerTestActivity1.class);
                    intent1.putExtra("test-type", mType1);
                    intent1.putExtra("wait-for-reclaim", mWaitForReclaim);
                    intent1.putExtra("name", codecName);
                    intent1.putExtra("mime", mimeType);
                    intent1.putExtra("width", width);
                    intent1.putExtra("height", height);
                    startActivityForResult(intent1, mRequestCodes[0]);
                    Thread.sleep(5000);  // wait for process to launch and allocate all codecs.

                    Intent intent2 = new Intent(context, ResourceManagerTestActivity2.class);
                    intent2.putExtra("test-type", mType2);
                    intent2.putExtra("name", codecName);
                    intent2.putExtra("mime", mimeType);
                    intent2.putExtra("width", width);
                    intent2.putExtra("height", height);
                    startActivityForResult(intent2, mRequestCodes[1]);

                    waitForActivitiesToComplete();
                } catch (Exception e) {
                    Log.d(TAG, "doTestReclaimResource got exception " + e.toString());
                }
            }
        };

        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        processActivityResults();
    }

    /**
     * creates allowable number of decoders at given resolution.
     * All the codecs are configured with the default importance (highest)
     * But, when we get a INSUFFICIENT_RESOURCE, we lower the importance of the
     * first codec so that we can create/start one more codec by reclaiming the
     * first codec (that has lower importance now)
     */
    public void doTestCodecImportanceReclaimResource(
            String codecName, String mimeType, int width, int height,
            boolean highResolution, boolean changeImportanceAtConfig)
            throws InterruptedException {
        mWaitForReclaim = true;
        Thread thread = new Thread() {
            @Override
            public void run() {
                try {
                    Context context = getApplicationContext();
                    Intent intent = new Intent(context, ResourceManagerTestActivity2.class);
                    intent.putExtra("test-type", mType1);
                    intent.putExtra("wait-for-reclaim", mWaitForReclaim);
                    intent.putExtra("name", codecName);
                    intent.putExtra("mime", mimeType);
                    if (width == 0 || height == 0) {
                        intent.putExtra("high-resolution", highResolution);
                    } else {
                        intent.putExtra("width", width);
                        intent.putExtra("height", height);
                    }
                    if (changeImportanceAtConfig) {
                        intent.putExtra("codec-importance-at-config", true);
                    } else {
                        intent.putExtra("codec-importance-later", true);
                    }
                    mStartedOnlyOneActivity = true;
                    startActivityForResult(intent, mRequestCodes[0]);
                    waitForOneActivityToComplete();
                } catch (Exception e) {
                    Log.d(TAG, "doTestCodecImportanceReclaimResource got exception "
                            + e.toString());
                }
            }
        };

        thread.start();
        Log.i(TAG, "Started and waiting for Activities");
        thread.join();
        Log.i(TAG, "Activities completed");

        // Since we have started one activity, set the other activity code to success.
        mResults[1] = RESULT_OK;
        processActivityResults();
    }

    /**
     * The max concurrent codec instances allowed to created
     * by the test activities.
     * Though we set this to 32 (or 8 on low ram devices), it could be
     * lesser than that, based on how many concurrent codec instances can be supported
     * by the oem implementation.
     */
    public static int getMaxCodecInstances(Context context) {
        boolean isLowRamDevice = context.getSystemService(ActivityManager.class).isLowRamDevice();
        if (isLowRamDevice) {
            return LOW_RAM_DEVICE_MAX_INSTANCES;
        }
        return MAX_INSTANCES;
    }
}

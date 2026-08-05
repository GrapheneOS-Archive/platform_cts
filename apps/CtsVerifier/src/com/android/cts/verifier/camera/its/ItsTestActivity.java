/*
 * Copyright (C) 2014 The Android Open Source Project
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

package com.android.cts.verifier.camera.its;

import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CameraMetadata;
import android.hardware.camera2.cts.CameraTestUtils;
import android.hardware.cts.helpers.CameraUtils;
import android.hardware.devicestate.DeviceState;
import android.hardware.devicestate.DeviceStateManager;
import android.mediapc.cts.common.PerformanceClassEvaluator;
import android.mediapc.cts.common.Requirement;
import android.mediapc.cts.common.Requirements;
import android.mediapc.cts.common.Requirements.FrontCameraCaptureLatencyRequirement;
import android.mediapc.cts.common.Requirements.FrontCameraStartupLatencyRequirement;
import android.mediapc.cts.common.Requirements.FrontCameraUltraHDRRequirement;
import android.mediapc.cts.common.Requirements.RearCameraCaptureLatencyRequirement;
import android.mediapc.cts.common.Requirements.RearCameraStartupLatencyRequirement;
import android.mediapc.cts.common.Requirements.RearCameraUltraHDRRequirement;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.text.method.ScrollingMovementMethod;
import android.util.Log;
import android.util.Pair;
import android.view.WindowManager;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.android.compatibility.common.util.ResultType;
import com.android.compatibility.common.util.ResultUnit;
import com.android.compatibility.common.util.TestResultHistory;
import com.android.cts.verifier.ArrayTestListAdapter;
import com.android.cts.verifier.CtsVerifierReportLog;
import com.android.cts.verifier.DialogTestListActivity;
import com.android.cts.verifier.R;
import com.android.cts.verifier.TestResult;
import com.android.cts.verifier.TestResultHistoryCollection;

import com.google.common.base.Function;
import com.google.common.collect.ImmutableMap;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.rules.TestName;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileDescriptor;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Abstract test activity class for camera features that require that the camera be aimed at a
 * specific test scene. This test activity requires a USB connection to a computer, and a
 * corresponding host-side run of the python scripts found in the CameraITS directory.
 */
public abstract class ItsTestActivity extends DialogTestListActivity {
    private static final String TAG = "ItsTestActivity";
    private static final String EXTRA_CAMERA_ID = "camera.its.extra.CAMERA_ID";
    private static final String EXTRA_RESULTS = "camera.its.extra.RESULTS";
    private static final String EXTRA_TABLET_NAME = "camera.its.extra.TABLET_NAME";
    private static final String EXTRA_VERSION = "camera.its.extra.VERSION";
    private static final String CURRENT_VERSION = "1.0";
    private static final String ACTION_ITS_RESULT =
            "com.android.cts.verifier.camera.its.ACTION_ITS_RESULT";
    private static final String ACTION_ITS_DO_JCA_CAPTURE =
            "com.android.cts.verifier.camera.its.ACTION_ITS_DO_JCA_CAPTURE";
    private static final String ACTION_ITS_DO_JCA_VIDEO_CAPTURE =
            "com.android.cts.verifier.camera.its.ACTION_ITS_DO_JCA_VIDEO_CAPTURE";
    private static final int REQUEST_IMAGE_CAPTURE = 1;
    private static final int REQUEST_VIDEO_CAPTURE = 2;
    private static final String JCA_PACKAGE_NAME = "com.google.jetpackcamera";
    private static final String JCA_ACTIVITY_NAME = "MainActivity";
    private static final String JCA_FILES_CHILD_PATHNAME = "Images/JCATestCaptures";
    private static final String JCA_VIDEO_FILES_CHILD_PATHNAME = "Videos/JCATestCaptures";
    private static final String JCA_DEBUG_MODE_KEY = "KEY_DEBUG_MODE";
    public static final String JCA_VIDEO_PATH_TAG = "JCA_VIDEO_CAPTURE_PATH";
    public static final String JCA_CAPTURE_PATHS_TAG = "JCA_CAPTURE_PATHS";
    public static final String JCA_CAPTURE_URIS_TAG = "JCA_CAPTURE_URIS";
    public static final String JCA_CAPTURE_STATUS_TAG = "JCA_CAPTURE_STATUS";
    public static final String JCA_DATE_TIME_TAG = "yyyyMMdd_HHmmss";

    private static final String PERF_METRICS = "perf_metrics";
    private static final String CAM_ID_KEY = "camera_id";
    private static final String TABLET_NAME_KEY = "tablet_name";
    private static final String FOLDED_STATE_KEY = "folded_state";
    private static final int PERF_METRICS_PERMANENT_KEY_COUNT = 3; // CAM_ID_KEY, TABLET_NAME_KEY, FOLDED_STATE_KEY

    private static final String PERF_METRICS_VERSION = "version";
    private static final String CURRENT_PERF_METRICS_VERSION = "16.0";

    private static final String RESULT_PASS = "PASS";
    private static final String RESULT_FAIL = "FAIL";
    private static final String RESULT_NOT_EXECUTED = "NOT_EXECUTED";
    private static final Set<String> RESULT_VALUES = new HashSet<String>(
            Arrays.asList(new String[] {RESULT_PASS, RESULT_FAIL, RESULT_NOT_EXECUTED}));
    private static final int MAX_SUMMARY_LEN = 200;

    private static final Pattern MPC12_CAMERA_LAUNCH_PATTERN =
            Pattern.compile("camera_launch_time_ms:(\\d+(\\.\\d+)?)");
    private static final Pattern MPC12_JPEG_CAPTURE_PATTERN =
            Pattern.compile("1080p_jpeg_capture_time_ms:(\\d+(\\.\\d+)?)");
    private static final Pattern MPC15_ULTRA_HDR_PATTERN =
            Pattern.compile("has_gainmap.*");
    private static final int AVAILABILITY_TIMEOUT_MS = 10;

    private static final Pattern PERF_METRICS_YUV_PLUS_JPEG_PATTERN =
            Pattern.compile("test_yuv_plus_jpeg_rms_diff:(\\d+(\\.\\d+)?)");
    private static final Pattern PERF_METRICS_YUV_JPEG_CAPTURE_SAMENESS_PATTERN =
            Pattern.compile("test_yuv_jpeg_capture_sameness_.*");
    private static final Pattern PERF_METRICS_MULTI_CAMERA_SWITCH_PATTERN =
            Pattern.compile("test_multi_camera_switch_.*");
    /* TODO b/346817862 - More concise regex. */
    private static final Pattern PERF_METRICS_YUV_PLUS_RAW_PATTERN =
            Pattern.compile("test_yuv_plus_raw.*");

    private static final String PERF_METRICS_KEY_PREFIX_YUV_PLUS = "yuv_plus_";
    private static final String PERF_METRICS_KEY_RAW = "raw_";
    private static final String PERF_METRICS_KEY_RAW10 = "raw10";
    private static final String PERF_METRICS_KEY_RAW12 = "raw12";
    private static final String PERF_METRICS_KEY_RMS_DIFF = "rms_diff";

    private static final Pattern PERF_METRICS_IMU_DRIFT_PATTERN =
            Pattern.compile("test_imu_drift_.*");
    private static final Pattern PERF_METRICS_SENSOR_FUSION_PATTERN =
            Pattern.compile("test_sensor_fusion_.*");

    private static final String PERF_METRICS_KEY_PREFIX_SENSOR_FUSION = "sensor_fusion";
    private static final String PERF_METRICS_KEY_CORR_DIST = "corr_dist";
    private static final String PERF_METRICS_KEY_OFFSET_MS = "offset_ms";

    private static final Pattern PERF_METRICS_BURST_CAPTURE_PATTERN =
            Pattern.compile("test_burst_capture_.*");

    private static final String PERF_METRICS_KEY_PREFIX_BURST_CAPTURE = "burst_capture";
    private static final String PERF_METRICS_KEY_FRAMEDURATION =
            "max_frame_time_minus_frameduration_ns";

    private static final Pattern PERF_METRICS_LOW_LIGHT_BOOST_PATTERN =
            Pattern.compile("test_low_light_boost_.*");
    private static final Pattern PERF_METRICS_EXTENSION_NIGHT_MODE_PATTERN =
            Pattern.compile("test_night_extension_.*");

    private static final String FEATURE_COMBINATION_QUERY_KEY = "feature_query_proto";

    private static final String PERF_METRICS_KEY_CHART_LUMA = "chart_luma";
    private static final String PERF_METRICS_KEY_AVG_LUMA = "avg_luma";
    private static final String PERF_METRICS_KEY_DELTA_AVG_LUMA = "delta_avg_luma";
    private static final String PERF_METRICS_KEY_PREFIX_NIGHT = "night_extension";
    private static final String PERF_METRICS_KEY_PREFIX_LOW_LIGHT = "low_light_boost";
    private static final String PERF_METRICS_KEY_PREFIX_NOISE_LUMA = "noise_luma";
    private static final String PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_U = "noise_chroma_u";
    private static final String PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_V = "noise_chroma_v";
    private static final String PERF_METRICS_KEY_PREFIX_REDUCTION_PERCENTAGE =
            "reduction_percentage";
    private static final String PERF_METRICS_KEY_PREFIX_YUV_JPEG_CAPTURE_SAMENESS =
            "yuv_jpeg_capture_sameness";
    private static final String PERF_METRICS_KEY_PREFIX_RMS_DIFF =
            "rms_diff";
    private static final String PERF_METRICS_KEY_PREFIX_MULTI_CAMERA_SWITCH =
            "multi_camera_switch";
    private static final String PERF_METRICS_KEY_PREFIX_CROSSOVER_ZOOM_RATIO =
            "crossover_zoom_ratio";

    private static final Pattern PERF_METRICS_DISTORTION_PATTERN =
            Pattern.compile("test_preview_distortion_.*");

    private static final Pattern PERF_METRICS_INTRINSIC_PATTERN =
            Pattern.compile("test_lens_intrinsic_calibration_.*");

    private static final Pattern PERF_METRICS_AEAWB_PATTERN =
            Pattern.compile("test_ae_awb_regions_.*");

    private static final Pattern PERF_METRICS_PREVIEW_ZOOM_PATTERN =
            Pattern.compile("test_preview_zoom_.*");
    private static final String REPORT_LOG_NAME = "CtsCameraItsTestCases";

    private static final String ZOOM = "zoom";
    private static final String TEST_PATTERN = "^test_";
    private static final Pattern PERF_METRICS_MULTICAM_PATTERN =
            Pattern.compile("test_multi_camera_switch_.*");

    private static final Pattern PERF_METRICS_PREVIEW_FRAME_DROP_PATTERN =
            Pattern.compile("test_preview_frame_drop_.*");

    private static final String PERF_METRICS_KEY_MAX_DELTA = "max_delta";
    private static final String PERF_METRICS_KEY_PREFIX_PREVIEW_FRAME_DROP =
            "preview_frame_drop";
    private static final Pattern SCENE_IP_METRICS_PATTERN =
            Pattern.compile("test_default_jca_ip_.*");

    private static final Pattern JPEG_R_METRICS_PATTERN =
            Pattern.compile("test_jca_jpegr_ip_.*");
    private static final Pattern PERF_METRICS_PREVIEW_STABILIZATION_FOV_PATTERN =
            Pattern.compile("test_preview_stabilization_fov_.*");
    private static final String PERF_METRICS_KEY_PREFIX_PREVIEW_STABILIZATION_FOV =
            "preview_stabilization_fov";

    private static final int TIME_TO_SET_RESULTS = 3;

    private final ResultReceiver mResultsReceiver = new ResultReceiver();
    private final BroadcastReceiver mCommandReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            Logt.i(TAG, "Received ITS test command");
            if (ACTION_ITS_DO_JCA_CAPTURE.equals(intent.getAction())) {
                Logt.i(TAG, "Doing JCA intent capture");
                doJcaCapture();
            } else if (ACTION_ITS_DO_JCA_VIDEO_CAPTURE.equals(intent.getAction())) {
                Logt.i(TAG, "Doing JCA video intent capture");
                doJcaVideoCapture();
            } else {
                Logt.e(TAG, "Unknown intent action " + intent.getAction());
            }
        }
    };
    private String mJcaCapturePath = "";
    private boolean mReceiverRegistered = false;

    public final TestName mTestName = new TestName();
    private  boolean mIsFoldableDevice = false;
    private  boolean mIsDeviceFolded = false;
    private  boolean mFoldedTestSetupDone = false;
    private  boolean mUnfoldedTestSetupDone = false;
    private  Set<Pair<String, String>> mUnavailablePhysicalCameras =
            new HashSet<Pair<String, String>>();
    private CameraManager mCameraManager = null;
    private DeviceStateManager mDeviceStateManager = null;
    private HandlerThread mCameraThread = null;
    private Handler mCameraHandler = null;

    // Initialized in onCreate
    List<String> mToBeTestedCameraIds = null;
    private  String mPrimaryRearCameraId = null;
    private  String mPrimaryFrontCameraId = null;
    private  List<String> mToBeTestedCameraIdsUnfolded = null;
    private  List<String> mToBeTestedCameraIdsFolded = null;
    private  String mPrimaryRearCameraIdUnfolded = null;
    private  String mPrimaryFrontCameraIdUnfolded = null;
    private ArrayTestListAdapter mAdapter;

    private static final int TYPE_STRING = 0;
    private static final int TYPE_DOUBLE = 1;
    private static final int TYPE_REPEAT_INT32 = 2;
    private static final int TYPE_BOOLEAN = 3;

    protected abstract List<String> getSceneIds();

    protected abstract List<String> getHiddenPhysicalCameraSceneIds();

    // Scenes
    private List<String> mSceneIds;
    private List<String> mHiddenPhysicalCameraSceneIds;

    protected ItsTestActivity(int layoutId, int titleId, int infoId, int buttonId) {
        super(layoutId, titleId, infoId, buttonId);
        this.mSceneIds = Collections.unmodifiableList(getSceneIds());
        this.mHiddenPhysicalCameraSceneIds =
                Collections.unmodifiableList(getHiddenPhysicalCameraSceneIds());
    }

    private static final ImmutableMap<String, Integer> mPerfMetricsTypeMap =
            ImmutableMap.<String, Integer>builder()
                    .put("camera_id", TYPE_STRING)
                    .put("folded_state", TYPE_STRING)
                    .put("yuv_plus_jpeg_rms_diff", TYPE_DOUBLE)
                    .put("yuv_plus_raw_rms_diff", TYPE_DOUBLE)
                    .put("imu_drift_duration_seconds", TYPE_DOUBLE)
                    .put("imu_drift_gyro_sampling_rate_hz", TYPE_DOUBLE)
                    .put("imu_drift_gyro_drift_degrees_xyz", TYPE_STRING)
                    .put("imu_drift_rv_sampling_rate_hz", TYPE_DOUBLE)
                    .put("imu_drift_rv_drift_degrees_xyz", TYPE_STRING)
                    .put("night_extension_chart_luma", TYPE_REPEAT_INT32)
                    .put("night_extension_avg_luma", TYPE_DOUBLE)
                    .put("night_extension_delta_avg_luma", TYPE_DOUBLE)
                    .put("low_light_boost_chart_luma", TYPE_REPEAT_INT32)
                    .put("low_light_boost_avg_luma", TYPE_DOUBLE)
                    .put("low_light_boost_delta_avg_luma", TYPE_DOUBLE)
                    .put("burst_capture_max_frame_time_minus_frameduration_ns", TYPE_DOUBLE)
                    .put("yuv_plus_raw10_rms_diff", TYPE_DOUBLE)
                    .put("sensor_fusion_corr_dist", TYPE_DOUBLE)
                    .put("sensor_fusion_offset_ms", TYPE_DOUBLE)
                    .put("ae_awb_regions_ae_y_change", TYPE_DOUBLE)
                    .put("tablet_name", TYPE_STRING)
                    .put("preview_distortion_min_zoom", TYPE_DOUBLE)
                    .put("preview_distortion_min_physical_id", TYPE_DOUBLE)
                    .put("preview_distortion_min_chkr_distortion_error", TYPE_DOUBLE)
                    .put("preview_distortion_min_chkr_chart_coverage", TYPE_DOUBLE)
                    .put("preview_distortion_min_aruco_distortion_error", TYPE_DOUBLE)
                    .put("preview_distortion_min_aruco_chart_coverage", TYPE_DOUBLE)
                    .put("preview_distortion_max_zoom", TYPE_DOUBLE)
                    .put("preview_distortion_max_physical_id", TYPE_DOUBLE)
                    .put("preview_distortion_max_chkr_distortion_error", TYPE_DOUBLE)
                    .put("preview_distortion_max_chkr_chart_coverage", TYPE_DOUBLE)
                    .put("preview_distortion_max_aruco_distortion_error", TYPE_DOUBLE)
                    .put("lens_intrinsic_calibration_max_principal_point_diff", TYPE_DOUBLE)
                    .put(
                            "lens_intrinsic_calibration_samples_principal_points_diff_detected",
                            TYPE_BOOLEAN)
                    .put("preview_zoom_max_rel_variation", TYPE_DOUBLE)
                    .put("preview_zoom_max_rel_variation_zoom", TYPE_DOUBLE)
                    .put("preview_zoom_rms_z_variations", TYPE_DOUBLE)
                    .put("preview_zoom_rms_rel_variations", TYPE_DOUBLE)
                    .put("feature_query_proto", TYPE_STRING)
                    .put("default_jca_ip_fov_match", TYPE_STRING)
                    .put("default_jca_ip_camera_hardware_level", TYPE_STRING)
                    .put("default_jca_ip_mean_brightness_diff", TYPE_DOUBLE)
                    .put("default_jca_ip_mean_white_balance_diff", TYPE_DOUBLE)
                    .put("default_jca_ip_mean_delta_ab_diff", TYPE_DOUBLE)
                    .put("jca_jpegr_ip_mean_white_balance_diff", TYPE_DOUBLE)
                    .put("preview_stabilization_fov_reduction_percentage", TYPE_DOUBLE)
                    .put("has_gainmap", TYPE_STRING)
                    .put("camera_launch_time_ms", TYPE_DOUBLE)
                    .build();
    // Assign the return value of JSONObject Get functions to stop
    // the compiler from optimizing away them. We use the Get functions
    // to catch type mismatch.
    private static volatile Object sUnused;


    // TODO: cache the following in saved bundle
    private Set<ResultKey> mAllScenes = null;
    // (camera, scene) -> (pass, fail)
    private final HashMap<ResultKey, Boolean> mExecutedScenes = new HashMap<>();
    // map camera id to ITS summary report path
    private final HashMap<ResultKey, String> mSummaryMap = new HashMap<>();
    private static final String MPC_LAUNCH_REQ_NUM = "2.2.7.2/7.5/H-1-6";
    private static final String MPC_JPEG_CAPTURE_REQ_NUM = "2.2.7.2/7.5/H-1-5";
    private static final String MPC_ULTRA_HDR_REQ_NUM = "2.2.7.2/7.5/H-1-20";
    // Performance class evaluator used for writing test result
    PerformanceClassEvaluator mPce = new PerformanceClassEvaluator(mTestName);

    RearCameraCaptureLatencyRequirement mRearJpegLatencyReq = null;
    FrontCameraCaptureLatencyRequirement mFrontJpegLatencyReq = null;
    RearCameraStartupLatencyRequirement mRearLaunchLatencyReq = null;
    FrontCameraStartupLatencyRequirement mFrontLaunchLatencyReq = null;
    FrontCameraUltraHDRRequirement mFrontUltraHdrReq = null;
    RearCameraUltraHDRRequirement mRearUltraHdrReq = null;

    private CtsVerifierReportLog mReportLog;
    // Json Array to store all jsob objects with ITS metrics information
    // stored in the report log
    private JSONArray mFinalPerfMetricsArr = new JSONArray();

    private final Map<String, List<String>> mDetailedErrors = new HashMap<>();

    private void addError(String key, String message) {
        List<String> errors = mDetailedErrors.get(key);
        if (errors == null) {
            errors = new ArrayList<>();
            mDetailedErrors.put(key, errors);
        }
        errors.add(message);
        Log.e(TAG, "ITS Error [" + key + "]: " + message);
    }

    private void addError(String key, String message, Throwable t) {
        addError(key, message + " : " + t.toString());
    }

    private static class HandlerExecutor implements Executor {
        private final Handler mHandler;

        HandlerExecutor(Handler handler) {
            mHandler = handler;
        }

        @Override
        public void execute(Runnable runCmd) {
            mHandler.post(runCmd);
        }
    }

    final class ResultKey {
        public final String cameraId;
        public final String sceneId;

        public ResultKey(String cameraId, String sceneId) {
            this.cameraId = cameraId;
            this.sceneId = sceneId;
        }

        @Override
        public boolean equals(final Object o) {
            if (o == null) {
                return false;
            }
            if (this == o) {
                return true;
            }
            if (o instanceof ResultKey) {
                final ResultKey other = (ResultKey) o;
                return cameraId.equals(other.cameraId) && sceneId.equals(other.sceneId);
            }
            return false;
        }

        @Override
        public int hashCode() {
            int h = cameraId.hashCode();
            h = ((h << 5) - h) ^ sceneId.hashCode();
            return h;
        }
    }

    public ItsTestActivity() {
        super(R.layout.its_main,
                R.string.camera_its_test,
                R.string.camera_its_test_info,
                R.string.camera_its_test);
    }

    private final Comparator<ResultKey> mComparator = new Comparator<ResultKey>() {
        @Override
        public int compare(ResultKey k1, ResultKey k2) {
            if (k1.cameraId.equals(k2.cameraId)) {
                return k1.sceneId.compareTo(k2.sceneId);
            }
            return k1.cameraId.compareTo(k2.cameraId);
        }
    };

    class ResultReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            Log.i(TAG, "Received result for Camera ITS tests");
            if (ACTION_ITS_RESULT.equals(intent.getAction())) {
                String version = intent.getStringExtra(EXTRA_VERSION);
                if (version == null || !version.equals(CURRENT_VERSION)) {
                    Log.e(TAG, "ITS result version mismatch. expect: " + CURRENT_VERSION
                            + ", actual: " + ((version == null) ? "null" : version));
                    ItsTestActivity.this.showToast(R.string.its_version_mismatch);
                    return;
                }

                String cameraId = intent.getStringExtra(EXTRA_CAMERA_ID);
                String results = intent.getStringExtra(EXTRA_RESULTS);
                String tabletName = intent.getStringExtra(EXTRA_TABLET_NAME);
                if (cameraId == null || results == null) {
                    Log.e(TAG, "cameraId = " + ((cameraId == null) ? "null" : cameraId)
                            + ", results = " + ((results == null) ? "null" : results)
                            + ", tabletName = " + ((tabletName == null) ? "null" : tabletName));
                    return;
                }

                if (mIsFoldableDevice) {
                    boolean isValidCamera = (mToBeTestedCameraIdsUnfolded != null
                            && mToBeTestedCameraIdsUnfolded.contains(cameraId))
                            || (mToBeTestedCameraIdsFolded != null
                            && mToBeTestedCameraIdsFolded.contains(cameraId));
                    if (!isValidCamera) {
                        Log.e(TAG, "Unknown camera id " + cameraId + " reported to ITS");
                        return;
                    }
                } else {
                    if (!mToBeTestedCameraIds.contains(cameraId)) {
                        Log.e(TAG, "Unknown camera id " + cameraId + " reported to ITS");
                        return;
                    }
                }

                setNotExecutedTestResults(mAdapter);
                try {
                    /* Sample JSON results string
                    {
                       "scene0":{
                          "result":"PASS",
                          "summary":"/sdcard/cam0_scene0.txt"
                       },
                       "scene1":{
                          "result":"NOT_EXECUTED"
                       },
                       "scene2":{
                          "result":"FAIL",
                          "summary":"/sdcard/cam0_scene2.txt"
                       }
                    }
                    */
                    JSONObject jsonResults = new JSONObject(results);
                    Log.d(TAG, "Results received:" + jsonResults.toString());
                    Set<String> scenes = new HashSet<>();
                    Iterator<String> keys = jsonResults.keys();
                    while (keys.hasNext()) {
                        scenes.add(keys.next());
                    }

                    JSONObject camJsonObj = new JSONObject();
                    // NOTE: Must increment PERF_METRICS_PERMANENT_KEY_COUNT when adding new
                    // permanent keys.
                    camJsonObj.put(CAM_ID_KEY, cameraId);
                    camJsonObj.put(TABLET_NAME_KEY, tabletName);
                    if (mIsFoldableDevice) {
                        camJsonObj.put(FOLDED_STATE_KEY, mIsDeviceFolded ? "folded" : "unfolded");
                    }

                    Set<Requirement> updatedMpcReqs = new HashSet<>();
                    // Clear stale errors from previous runs for this camera
                    mDetailedErrors.keySet().removeIf(k -> k.startsWith("Cam " + cameraId));

                    // Update test execution results
                    for (String scene : scenes) {
                        String errorKey = "Cam " + cameraId + ", " + scene;
                        try {
                            JSONObject sceneResult = jsonResults.getJSONObject(scene);
                            if (sceneResult.has(FOLDED_STATE_KEY)) {
                                camJsonObj.put(FOLDED_STATE_KEY,
                                        sceneResult.getString(FOLDED_STATE_KEY));
                            }
                            Log.v(TAG, sceneResult.toString());
                            String result = sceneResult.optString("result", null);
                            if (result == null) {
                                addError(errorKey, "Result for " + scene + " is null");
                                continue;
                            }
                            Log.i(TAG, "ITS camera" + cameraId + " "
                                    + scene + ": result:" + result);
                            if (!RESULT_VALUES.contains(result)) {
                                addError(errorKey, "Unknown result for " + scene + ": " + result);
                                continue;
                            }
                            ResultKey key = new ResultKey(cameraId, scene);
                            if (result.equals(RESULT_PASS) || result.equals(RESULT_FAIL)) {
                                boolean pass = result.equals(RESULT_PASS);
                                mExecutedScenes.put(key, pass);
                                // Get start/end time per camera/scene for
                                // result history collection.
                                mStartTime = sceneResult.getLong("start");
                                mEndTime = sceneResult.getLong("end");
                                String summary = sceneResult.optString("summary");
                                if (!summary.equals("")) {
                                    mSummaryMap.put(key, summary);
                                }
                                // Create history collection
                                TestResultHistoryCollection historyCollection =
                                        new TestResultHistoryCollection();
                                List<TestResultHistory.TestDetails> testDetails = new ArrayList<>();
                                if (!summary.equals("")) {
                                    addSubTestsToDetails(testDetails, summary);
                                }
                                mIsAutomated = true;
                                // Add the scene level history with details
                                String cleanTestId = testId(cameraId, scene);
                                int resultStatus = pass
                                        ? TestResult.TEST_RESULT_PASSED
                                        : TestResult.TEST_RESULT_FAILED;
                                historyCollection.addAll(
                                        cleanTestId,
                                        new HashSet<
                                                TestResultHistory.ExecutionRecord>(),
                                        testDetails);

                                setTestResult(cleanTestId, resultStatus,
                                        null /*testDetails*/, historyCollection);
                                Log.e(
                                        TAG,
                                        "setTestResult for " + cleanTestId + ": " + result);
                            } // do nothing for NOT_EXECUTED scenes

                            if (!sceneResult.isNull("mpc_metrics")) {
                                JSONArray metrics = sceneResult.getJSONArray("mpc_metrics");
                                for (int i = 0; i < metrics.length(); i++) {
                                    String mpcResult = metrics.getString(i);
                                    try {
                                        Requirement updatedReq =
                                                matchMpcResult(cameraId, mpcResult);
                                        if (updatedReq == null) {
                                            addError(errorKey,
                                                    "Error parsing MPC result string:"
                                                    + mpcResult);
                                        } else {
                                            updatedMpcReqs.add(updatedReq);
                                        }
                                    } catch (Exception e) {
                                        addError(errorKey,
                                                "Error parsing MPC result string:"
                                                + mpcResult, e);
                                    }
                                }
                            }

                            if (!sceneResult.isNull("performance_metrics")) {
                                JSONArray perfMetrics =
                                        sceneResult.getJSONArray("performance_metrics");
                                for (int i = 0; i < perfMetrics.length(); i++) {
                                    String perfResult = perfMetrics.getString(i);
                                    try {
                                        if (!matchPerfMetricsResult(perfResult, camJsonObj)) {
                                            addError(errorKey,
                                                    "Error parsing perf result string:"
                                                    + perfResult);
                                        }
                                    } catch (Exception e) {
                                        addError(errorKey,
                                                "Error parsing perf result string:"
                                                + perfResult, e);
                                    }
                                }
                            }

                            // Update feature combination query proto for each camera
                            if (!sceneResult.isNull(FEATURE_COMBINATION_QUERY_KEY)) {
                                try {
                                    JSONArray featureQueryProtos =
                                            sceneResult.getJSONArray(FEATURE_COMBINATION_QUERY_KEY);
                                    if (featureQueryProtos != null
                                            && featureQueryProtos.length() > 0) {
                                        String featureQueryProtoFileName =
                                                featureQueryProtos.getString(0);
                                        StringBuilder protoStrBuilder = new StringBuilder();
                                        appendFileContentToSummary(
                                                protoStrBuilder,
                                                "/sdcard/" + featureQueryProtoFileName,
                                                /*deleteFile*/ true);
                                        camJsonObj.put(
                                                FEATURE_COMBINATION_QUERY_KEY,
                                                protoStrBuilder.toString());
                                    }
                                } catch (Exception e) {
                                    addError(errorKey,
                                            "Error parsing feature combination query "
                                            + "proto", e);
                                }
                            }
                        } catch (JSONException e) {
                            addError(errorKey, "Failed to parse scene results", e);
                        }
                    }

                    // Save MPC info for any requirements that are ready.
                    List<Requirement> readyToSubmit = new ArrayList<>();
                    for (Requirement req : mPce.getRequirements()) {
                        // Submit if ready and (not yet submitted OR updated in this broadcast)
                        if (req.isReady()
                                && (!req.hasBeenSubmitted() || updatedMpcReqs.contains(req))) {
                            readyToSubmit.add(req);
                        }
                    }
                    if (!readyToSubmit.isEmpty()) {
                        mPce.submitAndVerify(readyToSubmit);
                    }

                    // Add performance metrics for all scenes along with camera_id as json arr
                    // to CtsVerifierReportLog for each camera.
                    appendJsonObjToMetrics(camJsonObj);
                } catch (org.json.JSONException e) {
                    Log.e(TAG, "Error reading json result string:" + results , e);
                    return;
                }

                // Set summary if all scenes reported for the current state
                Set<ResultKey> expectedScenes = mAllScenes;
                if (mIsFoldableDevice) {
                    expectedScenes = new HashSet<>();
                    List<String> currentCams = mIsDeviceFolded
                            ? mToBeTestedCameraIdsFolded : mToBeTestedCameraIdsUnfolded;
                    if (currentCams != null) {
                        for (ResultKey k : mAllScenes) {
                            if (currentCams.contains(k.cameraId)) {
                                if (k.cameraId.contains(mPrimaryFrontCameraId)) {
                                    if (mIsDeviceFolded && k.sceneId.endsWith("_folded")) {
                                        expectedScenes.add(k);
                                    } else if (!mIsDeviceFolded && !k.sceneId.endsWith("_folded")) {
                                        expectedScenes.add(k);
                                    }
                                } else {
                                    expectedScenes.add(k);
                                }
                            }
                        }
                    }
                }

                if (!expectedScenes.isEmpty() && mSummaryMap.keySet().containsAll(expectedScenes)) {
                    // Save test summary
                    StringBuilder summary = new StringBuilder();
                    for (String path : mSummaryMap.values()) {
                        appendFileContentToSummary(summary, path, /*deleteFile*/ false);
                    }

                    if (!mDetailedErrors.isEmpty()) {
                        summary.append("\n\n--- Parsing/Validation Errors ---\n");
                        Log.e(TAG, "ITS Test had parsing/validation errors:");
                        for (Map.Entry<String, List<String>> entry : mDetailedErrors.entrySet()) {
                            summary.append("[").append(entry.getKey()).append("]:\n");
                            Log.e(TAG, "[" + entry.getKey() + "]:");
                            for (String error : entry.getValue()) {
                                summary.append("  - ").append(error).append("\n");
                                Log.e(TAG, "  " + error);
                            }
                        }
                    }

                    if (summary.length() > MAX_SUMMARY_LEN) {
                        Log.w(TAG, "ITS summary report too long: len: " + summary.length());
                    }
                    ItsTestActivity.this.getReportLog().setSummary(
                            summary.toString(), 1.0, ResultType.NEUTRAL, ResultUnit.NONE);
                }

                // The result settings are asynchronous, wait before other operations. Otherwise,
                // the exported test_result.xml file may be empty.
                sleep(TIME_TO_SET_RESULTS);

                // Display current progress
                StringBuilder progress = new StringBuilder();
                for (ResultKey k : mAllScenes) {
                    String status = RESULT_NOT_EXECUTED;
                    if (mExecutedScenes.containsKey(k)) {
                        status = mExecutedScenes.get(k) ? RESULT_PASS : RESULT_FAIL;
                    }
                    progress.append(String.format("Cam %s, %s: %s\n",
                            k.cameraId, k.sceneId, status));
                }
                TextView progressView = (TextView) findViewById(R.id.its_progress);
                progressView.setMovementMethod(new ScrollingMovementMethod());
                progressView.setText(progress.toString());


                // Enable pass button if all scenes pass
                boolean allScenesPassed = true;
                for (ResultKey k : mAllScenes) {
                    Boolean pass = mExecutedScenes.get(k);
                    if (pass == null || pass == false) {
                        allScenesPassed = false;
                        break;
                    }
                }
                if (allScenesPassed) {
                    Log.i(TAG, "All scenes passed.");
                    // Enable pass button
                    ItsTestActivity.this.getPassButton().setEnabled(true);
                    ItsTestActivity.this.setTestResultAndFinish(true);
                } else {
                    ItsTestActivity.this.getPassButton().setEnabled(false);
                }
            }
        }

        private void appendJsonObjToMetrics(JSONObject newObj) {
            String cameraId = "unknown";
            try {
                cameraId = newObj.getString(CAM_ID_KEY);
                String tabletName = newObj.getString(TABLET_NAME_KEY);
                String foldedState = newObj.optString(FOLDED_STATE_KEY, "");

                boolean foundCameraIdAndTablet = false;
                for (int i = mFinalPerfMetricsArr.length() - 1; i >= 0; i--) {
                    JSONObject obj = mFinalPerfMetricsArr.getJSONObject(i);
                    if (!obj.getString(CAM_ID_KEY).equals(cameraId)
                            || !obj.getString(TABLET_NAME_KEY).equals(tabletName)
                            || !obj.optString(FOLDED_STATE_KEY, "").equals(foldedState)) {
                        continue;
                    }

                    // Merge the new JSON object with existing object of the same camera
                    // ID, tablet and folded state.
                    Iterator<String> keys = newObj.keys();
                    while (keys.hasNext()) {
                        String key = keys.next();
                        Object value = newObj.get(key);
                        obj.put(key, value);
                    }

                    foundCameraIdAndTablet = true;
                }

                if (!foundCameraIdAndTablet) {
                    mFinalPerfMetricsArr.put(newObj);
                }
            } catch (JSONException e) {
                addError("Cam " + cameraId + " JSON Merging", "Error merging JSON objects", e);
            }

            // Validate and submit the report log generates a
            // CtsCameraITSTestCases.reportlog.json on device at path
            // /sdcard/ReportLogFiles
            validatePerfMetrics();
            try {
                mReportLog.addValues(PERF_METRICS, mFinalPerfMetricsArr);
                mReportLog.addValue(
                        PERF_METRICS_VERSION,
                        CURRENT_PERF_METRICS_VERSION,
                        ResultType.NEUTRAL,
                        ResultUnit.NONE);
                mReportLog.submit();
            } catch (Exception e) {
                addError("Cam " + cameraId + " ReportLog Submit", "Failed to submit report log", e);
            }
        }

        private void appendFileContentToSummary(
                StringBuilder summary, String path, boolean deleteFile) {
            BufferedReader reader = null;
            File file = null;
            try {
                file = new File(path);
                reader = new BufferedReader(new FileReader(file));
                String line = null;
                do {
                    line = reader.readLine();
                    if (line != null) {
                        summary.append(line);
                        summary.append("\n");
                    }
                } while (line != null);
            } catch (FileNotFoundException e) {
                Log.e(TAG, "Cannot find ITS summary file at " + path);
                summary.append("Cannot find ITS summary file at " + path);
            } catch (IOException e) {
                Log.e(TAG, "IO exception when trying to read " + path);
                summary.append("IO exception when trying to read " + path);
            } finally {
                if (reader != null) {
                    try {
                        reader.close();
                    } catch (IOException e) {
                        String errorMessage = "IO exception when trying to close reader";
                        Log.e(TAG, errorMessage);
                        summary.append(errorMessage);
                    }
                }

                if (deleteFile) {
                    file.delete();
                }
            }
        }

        private Requirement matchMpcResult(String cameraId, String mpcResult) {
            Matcher launchMatcher = MPC12_CAMERA_LAUNCH_PATTERN.matcher(mpcResult);
            boolean launchMatches = launchMatcher.matches();

            Matcher jpegMatcher = MPC12_JPEG_CAPTURE_PATTERN.matcher(mpcResult);
            boolean jpegMatches = jpegMatcher.matches();

            Matcher gainmapMatcher = MPC15_ULTRA_HDR_PATTERN.matcher(mpcResult);
            boolean gainmapMatches = gainmapMatcher.matches();
            Log.i(TAG, "mpcResult: " + mpcResult);

            if (!launchMatches && !jpegMatches && !gainmapMatches) {
                return null;
            }
            if (!cameraId.equals(mPrimaryRearCameraId)
                    && !cameraId.equals(mPrimaryFrontCameraId)) {
                return null;
            }

            Requirement updatedReq = null;
            if (launchMatches) {
                float latency = Float.parseFloat(launchMatcher.group(1));
                if (cameraId.equals(mPrimaryRearCameraId)) {
                    mRearLaunchLatencyReq.setLatencyMs(latency);
                    updatedReq = mRearLaunchLatencyReq;
                } else {
                    mFrontLaunchLatencyReq.setLatencyMs(latency);
                    updatedReq = mFrontLaunchLatencyReq;
                }

            } else if (jpegMatches) {
                float latency = Float.parseFloat(jpegMatcher.group(1));
                if (cameraId.equals(mPrimaryRearCameraId)) {
                    mRearJpegLatencyReq.setLatencyMs(latency);
                    updatedReq = mRearJpegLatencyReq;
                } else {
                    mFrontJpegLatencyReq.setLatencyMs(latency);
                    updatedReq = mFrontJpegLatencyReq;
                }

            } else {
                Log.i(TAG, "Gainmap pattern matches");
                String result = mpcResult.split(":")[1];
                boolean hasGainMap = false;
                if (result.equals("true")) {
                    hasGainMap = true;
                }
                if (cameraId.equals(mPrimaryRearCameraId)) {
                    mRearUltraHdrReq.setUltraHdrSupported(hasGainMap);
                    updatedReq = mRearUltraHdrReq;
                } else {
                    mFrontUltraHdrReq.setUltraHdrSupported(hasGainMap);
                    updatedReq = mFrontUltraHdrReq;
                }

            }
            return updatedReq;
        }

        private void validatePerfMetrics() {
            // Clear old validation errors
            mDetailedErrors.keySet().removeIf(k -> k.endsWith("Validation"));

            // Verify all Perf Metrics JSON making sure their values match types.
            for (int i = 0; i < mFinalPerfMetricsArr.length(); i++) {
                try {
                    JSONObject obj = mFinalPerfMetricsArr.getJSONObject(i);
                    String cameraId = obj.optString(CAM_ID_KEY, "unknown");
                    String validationKey = "Cam " + cameraId + " Validation";
                    for (Map.Entry<String, Integer> entry : mPerfMetricsTypeMap.entrySet()) {
                        String key = entry.getKey();
                        Integer type = entry.getValue();

                        if (!obj.has(key)) {
                            continue;
                        }

                        try {
                            switch (type) {
                                case TYPE_STRING:
                                    sUnused = obj.getString(key);
                                    break;
                                case TYPE_DOUBLE:
                                    sUnused = obj.getDouble(key);
                                    break;
                                case TYPE_BOOLEAN:
                                    sUnused = obj.getBoolean(key);
                                    break;
                                case TYPE_REPEAT_INT32: {
                                    JSONArray intArray = obj.getJSONArray(key);
                                    for (int j = 0; j < intArray.length(); j++) {
                                        sUnused = intArray.getInt(j);
                                    }
                                }
                                    break;
                                default:
                                    addError(validationKey, "Unhandled ITS Metrics type " + type + " for key " + key);
                            }
                        } catch (JSONException e) {
                            addError(validationKey, "Validation failed for key " + key + ", expected type " + type, e);
                            obj.remove(key);
                        }
                    }
                } catch (JSONException e) {
                    addError("Validation", "Error reading object from mFinalPerfMetricsArr", e);
                }
            }
        }

        private void parsePerfMetrics(String perfMetricsResult, JSONObject obj,
                List<String> floatKeys, List<String> booleanKeys, List<String> integerKeys)
                throws org.json.JSONException {
            String result = perfMetricsResult.replaceFirst(TEST_PATTERN, "");
            String resultKey = result.split(":")[0].strip();
            String strValue = result.split(":")[1].strip();

            // Do not write "None" due to incompatibility with various protobuf
            // types.
            if (strValue.equalsIgnoreCase("None")) {
                return;
            }

            if (floatKeys.stream().anyMatch(resultKey::contains)) {
                float value = Float.parseFloat(strValue);
                obj.put(resultKey, value);
            } else if (booleanKeys.stream().anyMatch(resultKey::contains)) {
                boolean value = Boolean.parseBoolean(strValue);
                obj.put(resultKey, value);
            } else if (integerKeys.stream().anyMatch(resultKey::contains)) {
                int value = Integer.parseInt(strValue);
                obj.put(resultKey, value);
            } else {
                obj.put(resultKey, strValue);
            }
        }

        private boolean matchPerfMetricsResult(String perfMetricsResult, JSONObject obj) throws org.json.JSONException {
            Matcher yuvPlusJpegMetricsMatcher = PERF_METRICS_YUV_PLUS_JPEG_PATTERN.matcher(
                        perfMetricsResult);
            boolean yuvPlusJpegMetricsMatches = yuvPlusJpegMetricsMatcher.matches();

            Matcher yuvPlusRawMetricsMatcher = PERF_METRICS_YUV_PLUS_RAW_PATTERN.matcher(
                        perfMetricsResult);
            boolean yuvPlusRawMetricsMatches = yuvPlusRawMetricsMatcher.matches();

            Matcher yuvJpegCaptureSamenessMetricsMatcher =
                    PERF_METRICS_YUV_JPEG_CAPTURE_SAMENESS_PATTERN.matcher(perfMetricsResult);
            boolean yuvJpegCaptureSamenessMetricsMatches =
                    yuvJpegCaptureSamenessMetricsMatcher.matches();

            Matcher multiCameraSwitchMetricsMatcher =
                    PERF_METRICS_MULTI_CAMERA_SWITCH_PATTERN.matcher(perfMetricsResult);
            boolean multiCameraSwitchMetricsMatches =
                    multiCameraSwitchMetricsMatcher.matches();

            Matcher imuDriftMetricsMatcher = PERF_METRICS_IMU_DRIFT_PATTERN.matcher(
                        perfMetricsResult);
            boolean imuDriftMetricsMatches = imuDriftMetricsMatcher.matches();

            Matcher sensorFusionMetricsMatcher = PERF_METRICS_SENSOR_FUSION_PATTERN.matcher(
                        perfMetricsResult);
            boolean sensorFusionMetricsMatches = sensorFusionMetricsMatcher.matches();

            Matcher burstCaptureMetricsMatcher = PERF_METRICS_BURST_CAPTURE_PATTERN.matcher(
                        perfMetricsResult);
            boolean burstCaptureMetricsMatches = burstCaptureMetricsMatcher.matches();

            Matcher distortionMetricsMatcher = PERF_METRICS_DISTORTION_PATTERN.matcher(
                    perfMetricsResult);
            boolean distortionMetricsMatches = distortionMetricsMatcher.matches();

            Matcher intrinsicMetricsMatcher = PERF_METRICS_INTRINSIC_PATTERN.matcher(
                    perfMetricsResult);
            boolean intrinsicMetricsMatches = intrinsicMetricsMatcher.matches();

            Matcher lowLightBoostMetricsMatcher =
                    PERF_METRICS_LOW_LIGHT_BOOST_PATTERN.matcher(perfMetricsResult);
            boolean lowLightBoostMetricsMatches = lowLightBoostMetricsMatcher.matches();

            Matcher nightModeExtensionMetricsMatcher =
                    PERF_METRICS_EXTENSION_NIGHT_MODE_PATTERN.matcher(perfMetricsResult);
            boolean nightModeExtensionMetricsMatches = nightModeExtensionMetricsMatcher.matches();

            Matcher aeAwbMetricsMatcher = PERF_METRICS_AEAWB_PATTERN.matcher(
                    perfMetricsResult);
            boolean aeAwbMetricsMatches = aeAwbMetricsMatcher.matches();

            Matcher previewZoomMetricsMatcher = PERF_METRICS_PREVIEW_ZOOM_PATTERN.matcher(
                    perfMetricsResult);
            boolean previewZoomMetricsMatches = previewZoomMetricsMatcher.matches();

            Matcher multiCamMetricsMatcher = PERF_METRICS_MULTICAM_PATTERN.matcher(
                    perfMetricsResult);
            boolean multiCamMetricsMatches = multiCamMetricsMatcher.matches();

            Matcher sceneIpMetricsMatcher = SCENE_IP_METRICS_PATTERN.matcher(
                    perfMetricsResult);
            boolean sceneIpMetricsMatches = sceneIpMetricsMatcher.matches();

            Matcher jpegRMetricsMatcher = JPEG_R_METRICS_PATTERN.matcher(
                    perfMetricsResult);
            boolean jpegRMetricsMatches = jpegRMetricsMatcher.matches();

            Matcher previewFrameDropMetricsMatcher =
                    PERF_METRICS_PREVIEW_FRAME_DROP_PATTERN.matcher(perfMetricsResult);
            boolean previewFrameDropMetricsMatches = previewFrameDropMetricsMatcher.matches();

            Matcher previewStabilizationFovMetricsMatcher =
                    PERF_METRICS_PREVIEW_STABILIZATION_FOV_PATTERN.matcher(perfMetricsResult);
            boolean previewStabilizationFovMetricsMatches = previewStabilizationFovMetricsMatcher.matches();


            if (!yuvPlusJpegMetricsMatches && !yuvPlusRawMetricsMatches
                        && !yuvJpegCaptureSamenessMetricsMatches && !imuDriftMetricsMatches
                        && !sensorFusionMetricsMatches && !burstCaptureMetricsMatches
                        && !distortionMetricsMatches && !intrinsicMetricsMatches
                        && !lowLightBoostMetricsMatches && !nightModeExtensionMetricsMatches
                        && !aeAwbMetricsMatches && !multiCamMetricsMatches
                        && !previewFrameDropMetricsMatches && !previewZoomMetricsMatches
                        && !previewStabilizationFovMetricsMatches && !sceneIpMetricsMatches
                        && !jpegRMetricsMatches && !multiCameraSwitchMetricsMatches) {
                return false;
            }


                if (yuvPlusJpegMetricsMatches) {
                    Log.i(TAG, "yuv plus jpeg pattern matches");
                    float diff = Float.parseFloat(yuvPlusJpegMetricsMatcher.group(1));
                    obj.put("yuv_plus_jpeg_rms_diff", diff);
                }

                if (yuvPlusRawMetricsMatches) {
                    Log.i(TAG, "yuv plus raw pattern matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_YUV_PLUS, perfMetricsResult, obj);
                }

                if (yuvJpegCaptureSamenessMetricsMatches) {
                    Log.i(TAG, "yuv jpeg capture sameness pattern matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_YUV_JPEG_CAPTURE_SAMENESS,
                            perfMetricsResult, obj);
                }

                if (imuDriftMetricsMatches) {
                    Log.i(TAG, "imu drift matches");
                    // remove "test_" from the result
                    String result = perfMetricsResult.replaceFirst(TEST_PATTERN, "");
                    String resultKey = result.split(":")[0].strip();
                    if (resultKey.contains("seconds") || resultKey.contains("hz")) {
                        float value = Float.parseFloat(result.split(":")[1].strip());
                        obj.put(resultKey, value);
                    } else {
                        String value = result.split(":")[1].strip();
                        obj.put(resultKey, value);
                    }
                }

                if (sensorFusionMetricsMatches) {
                    Log.i(TAG, "sensor fusion matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_SENSOR_FUSION, perfMetricsResult,
                            obj);
                }

                if (burstCaptureMetricsMatches) {
                    Log.i(TAG, "burst capture matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_BURST_CAPTURE, perfMetricsResult,
                            obj);
                }

                if (distortionMetricsMatches) {
                    List<String> floatKeys = Arrays.asList(ZOOM, "distortion_error",
                            "chart_coverage");
                    List<String> integerKeys = Arrays.asList("physical_id");
                    parsePerfMetrics(perfMetricsResult, obj, floatKeys, Collections.emptyList(),
                            integerKeys);
                }
                if (intrinsicMetricsMatches) {
                    List<String> floatKeys = Arrays.asList("max_principal_point_diff");
                    List<String> booleanKeys = Arrays.asList(
                            "samples_principal_points_diff_detected");
                    parsePerfMetrics(perfMetricsResult, obj, floatKeys, booleanKeys,
                            Collections.emptyList());
                }
                if (aeAwbMetricsMatches) {
                    List<String> floatKeys = Arrays.asList("_change");
                    parsePerfMetrics(perfMetricsResult, obj, floatKeys, Collections.emptyList(),
                            Collections.emptyList());
                }
                if (previewZoomMetricsMatches) {
                    List<String> floatKeys = Arrays.asList("_variation");
                    parsePerfMetrics(perfMetricsResult, obj, floatKeys, Collections.emptyList(),
                            Collections.emptyList());
                }

                if (lowLightBoostMetricsMatches) {
                    Log.i(TAG, "low light boost matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_LOW_LIGHT, perfMetricsResult, obj);
                }

                if (nightModeExtensionMetricsMatches) {
                    Log.i(TAG, "night mode extension matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_NIGHT, perfMetricsResult, obj);
                }

                if (multiCamMetricsMatches) {
                    Log.i(TAG, "multi cam metrics matches");
                    addMultiCamPerfMetricsResult(perfMetricsResult, obj);
                }

                if (multiCameraSwitchMetricsMatches) {
                    Log.i(TAG, "multi camera switch metrics matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_MULTI_CAMERA_SWITCH,
                            perfMetricsResult, obj);
                }

                if (sceneIpMetricsMatches) {
                    Log.i(TAG, "Scene IP metrics matches");
                    addSceneIpPerfMetricsResult(perfMetricsResult, obj);
                }

                if (jpegRMetricsMatches) {
                    Log.i(TAG, "JPEG_R metrics matches");
                    addJpegRPerfMetricsResult(perfMetricsResult, obj);
                }

                if (previewFrameDropMetricsMatches) {
                    Log.i(TAG, "preview frame drop matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_PREVIEW_FRAME_DROP,
                            perfMetricsResult, obj);
                }

                if (previewStabilizationFovMetricsMatches) {
                    Log.i(TAG, "preview stabilization fov matches");
                    addPerfMetricsResult(PERF_METRICS_KEY_PREFIX_PREVIEW_STABILIZATION_FOV,
                            perfMetricsResult, obj);
                }



            return true;
        }
    }

    private void addMultiCamPerfMetricsResult(String perfMetricsResult,
            JSONObject obj) throws org.json.JSONException {
        String[] parts = perfMetricsResult.split(":", 2); // Limit to 2 to avoid splitting values
        if (parts.length == 2) {
            String key = parts[0].trim().replaceFirst(TEST_PATTERN, "");
            String value = parts[1].trim();
            Log.i(TAG, "Key: " + key);
            Log.i(TAG, "Value: " + value);
            obj.put(key, value);
        } else {
            Log.i(TAG, "Invalid output string");
        }
    }

    private void addSceneIpPerfMetricsResult(String perfMetricsResult,
            JSONObject obj) throws org.json.JSONException {
        Log.i(TAG, "Adding Scene IP perf metrics results");
        addTypedPerfMetricsResult(perfMetricsResult, obj);
    }

    private void addJpegRPerfMetricsResult(String perfMetricsResult,
            JSONObject obj) throws org.json.JSONException {
        Log.i(TAG, "Adding JPEG_R perf metrics results");
        addTypedPerfMetricsResult(perfMetricsResult, obj);
    }

    private void addTypedPerfMetricsResult(String perfMetricsResult,
            JSONObject obj) throws org.json.JSONException {
        String[] parts = perfMetricsResult.split(":", 2); // Limit to 2 to avoid splitting values
        if (parts.length == 2) {
            String key = parts[0].trim().replaceFirst(TEST_PATTERN, "");
            String value = parts[1].trim();
            Log.i(TAG, "Key: " + key);
            Log.i(TAG, "Value: " + value);

            if (mPerfMetricsTypeMap.containsKey(key)) {
                int type = mPerfMetricsTypeMap.get(key);
                switch (type) {
                    case TYPE_DOUBLE:
                        obj.put(key, Float.parseFloat(value));
                        break;
                    case TYPE_BOOLEAN:
                        obj.put(key, Boolean.parseBoolean(value));
                        break;
                    case TYPE_REPEAT_INT32:
                        JSONArray intArray = new JSONArray();
                        String[] intStrings = value.replace("[", "").replace("]", "").split(",");
                        for (String s : intStrings) {
                            if (!s.trim().isEmpty()) {
                                intArray.put(Integer.parseInt(s.trim()));
                            }
                        }
                        obj.put(key, intArray);
                        break;
                    case TYPE_STRING:
                    default:
                        obj.put(key, value);
                        break;
                }
            } else {
                obj.put(key, value);
            }
        } else {
            Log.i(TAG, "Invalid output string");
        }
    }

    /* TODO b/346817862 - Move logic to regex as string splits and trims are brittle. */
    private void addPerfMetricsResult(String keyPrefix, String perfMetricsResult,
            JSONObject obj) throws org.json.JSONException {
        // remove "test_" from the result
        String result = perfMetricsResult.replaceFirst("^test_", "");
        String resultKey = result.split(":")[0].strip();
        String value = result.split(":")[1].strip();
        if (resultKey.contains(PERF_METRICS_KEY_CHART_LUMA)) {
            int[] chartLumaValues = Arrays.stream(value.substring(1, value.length() - 1)
                    .split(","))
                    .map(String::trim)
                    .mapToInt(Integer::parseInt)
                    .toArray();
            JSONArray chartLumaValuesJson = new JSONArray();
            for (int luma : chartLumaValues) {
                chartLumaValuesJson.put(luma);
            }
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_CHART_LUMA, chartLumaValuesJson);
        } else if (resultKey.contains(PERF_METRICS_KEY_DELTA_AVG_LUMA)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_DELTA_AVG_LUMA, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_AVG_LUMA)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_AVG_LUMA, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_NOISE_LUMA)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_NOISE_LUMA, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_U)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_U, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_V)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_NOISE_CHROMA_V, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_RAW)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + PERF_METRICS_KEY_RAW + PERF_METRICS_KEY_RMS_DIFF, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_RAW10)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + PERF_METRICS_KEY_RAW10 + "_" + PERF_METRICS_KEY_RMS_DIFF,
                    floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_RAW12)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + PERF_METRICS_KEY_RAW12 + "_" + PERF_METRICS_KEY_RMS_DIFF,
                    floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_BURST_CAPTURE)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_FRAMEDURATION, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_CORR_DIST)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_CORR_DIST, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_OFFSET_MS)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_OFFSET_MS, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_MAX_DELTA)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_MAX_DELTA, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_REDUCTION_PERCENTAGE)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_REDUCTION_PERCENTAGE, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_RMS_DIFF)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_RMS_DIFF, floatValue);
        } else if (resultKey.contains(PERF_METRICS_KEY_PREFIX_CROSSOVER_ZOOM_RATIO)) {
            BigDecimal floatValue = new BigDecimal(value);
            obj.put(keyPrefix + "_" + PERF_METRICS_KEY_PREFIX_CROSSOVER_ZOOM_RATIO, floatValue);
        }
    }

    private class FoldStateListener implements
            DeviceStateManager.DeviceStateCallback {
        private int[] mFoldedDeviceStates;
        private boolean mFirstFoldCheck = false;

        FoldStateListener(Context context) {
            Resources systemRes = Resources.getSystem();
            int foldedStatesArrayIdentifier = systemRes.getIdentifier("config_foldedDeviceStates",
                    "array", "android");
            mFoldedDeviceStates = systemRes.getIntArray(foldedStatesArrayIdentifier);
        }

        @Override
        public final void onDeviceStateChanged(DeviceState state) {
            int stateIdentifier = state.getIdentifier();
            boolean folded = CameraTestUtils.contains(mFoldedDeviceStates, stateIdentifier);
            Log.i(TAG, "Is device folded? " + mIsDeviceFolded);
            if (!mFirstFoldCheck || mIsDeviceFolded != folded) {
                mIsDeviceFolded = folded;
                mFirstFoldCheck = true;
                if (mFoldedTestSetupDone && mUnfoldedTestSetupDone) {
                    Log.i(TAG, "Setup is done for both the states.");
                } else {
                    runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Log.i(TAG, "set up from onStateChanged");
                            getCameraIdsForFoldableDevice();
                            setupItsTestsForFoldableDevice(mAdapter);
                        }
                    });
                }
            } else {
                Log.i(TAG, "Last state is same as new state.");
            }
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        // Hide the test if all camera devices are legacy
        mCameraManager = this.getSystemService(CameraManager.class);
        if (mReportLog == null) {
            mReportLog =
                    new CtsVerifierReportLog(REPORT_LOG_NAME, "camera_its_results");
        }

        try {
            JSONObject itsResultsObj = mReportLog.getReportLogForStream();
            if (itsResultsObj != null && itsResultsObj.has(PERF_METRICS)) {
                mFinalPerfMetricsArr = itsResultsObj.getJSONArray(PERF_METRICS);
            }
        } catch (Exception e) {
            Log.e(TAG, "Exception: " + e);
        }

        Context context = this.getApplicationContext();
        if (mAllScenes == null) {
            mAllScenes = new TreeSet<>(mComparator);
        }
        mCameraThread = new HandlerThread("ItsTestActivityThread");
        mCameraThread.start();
        mCameraHandler = new Handler(mCameraThread.getLooper());
        HandlerExecutor handlerExecutor = new HandlerExecutor(mCameraHandler);
        // mIsFoldableDevice is set True for foldables to listen to callback
        // in FoldStateListener
        mIsFoldableDevice = isFoldableDevice();
        Log.i(TAG, "Is device foldable? " + mIsFoldableDevice);
        if (mIsFoldableDevice) {
            FoldStateListener foldStateListener = new FoldStateListener(context);
            mDeviceStateManager = context.getSystemService(DeviceStateManager.class);
            // onStateChanged will be called upon registration which helps determine
            // if the foldable device has changed the folded/unfolded state or not.
            mDeviceStateManager.registerCallback(handlerExecutor, foldStateListener);
        }
        if (!mIsFoldableDevice) {
            try {
                ItsUtils.ItsCameraIdList cameraIdList =
                        ItsUtils.getItsCompatibleCameraIds(mCameraManager);
                mToBeTestedCameraIds = cameraIdList.mCameraIdCombos;
                mPrimaryRearCameraId = cameraIdList.mPrimaryRearCameraId;
                mPrimaryFrontCameraId = cameraIdList.mPrimaryFrontCameraId;
                initMpcRequirements();
            } catch (ItsException e) {
                Toast.makeText(ItsTestActivity.this,
                        "Received error from camera service while checking device capabilities: "
                                + e, Toast.LENGTH_SHORT).show();
            }
        }

        // Access the build number from the generated BuildConfig
        String buildNumber = BuildConfig.BUILD_NUMBER;
        Log.i(TAG, "CtsVerifier ITS Test. Android Build Number: " + buildNumber);

        if ("local".equals(buildNumber)) {
            Log.w(TAG, "Note: This appears to be a local build.");
        } else {
            // Potentially add logic specific to official builds
            Log.i(TAG, "Running on build from ab/" + buildNumber);
        }


        super.onCreate(savedInstanceState);

        if (!mIsFoldableDevice) {
            if (mToBeTestedCameraIds.size() == 0) {
                showToast(R.string.all_exempted_devices);
                ItsTestActivity.this.getReportLog().setSummary(
                        "PASS: all cameras on this device are exempted from ITS",
                        1.0, ResultType.NEUTRAL, ResultUnit.NONE);
                setTestResultAndFinish(true);
            }
        }
        // Default locale must be set to "en-us"
        Locale locale = Locale.getDefault();
        if (!Locale.US.equals(locale)) {
            String toastMessage = "Unsupported default language " + locale + "! "
                    + "Please switch the default language to English (United States) in "
                    + "Settings > Language & input > Languages";
            Toast.makeText(ItsTestActivity.this, toastMessage, Toast.LENGTH_LONG).show();
            ItsTestActivity.this.getReportLog().setSummary(
                    "FAIL: Default language is not set to " + Locale.US,
                    1.0, ResultType.NEUTRAL, ResultUnit.NONE);
            setTestResultAndFinish(false);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }

    private List<String> getCameraIdsAvailableForTesting() {
        List<String> toBeTestedCameraIds = new ArrayList<String>();
        List<String> availableCameraIdList = new ArrayList<String>();
        try {
            ItsUtils.ItsCameraIdList cameraIdList =
                    ItsUtils.getItsCompatibleCameraIds(mCameraManager);
            toBeTestedCameraIds = cameraIdList.mCameraIdCombos;
            mPrimaryRearCameraId = cameraIdList.mPrimaryRearCameraId;
            mPrimaryFrontCameraId = cameraIdList.mPrimaryFrontCameraId;
            initMpcRequirements();
            mUnavailablePhysicalCameras = getUnavailablePhysicalCameras();
            Log.i(TAG, "unavailablePhysicalCameras:"
                    + mUnavailablePhysicalCameras.toString());
            for (String str : toBeTestedCameraIds) {
                if (str.contains(".")) {
                    String[] strArr = str.split("\\.");
                    if (mUnavailablePhysicalCameras.contains(new Pair<>(strArr[0], strArr[1]))) {
                        toBeTestedCameraIds.remove(str);
                    }
                }
            }
            Log.i(TAG, "AvailablePhysicalCameras to be tested:"
                    + Arrays.asList(toBeTestedCameraIds.toString()));
        } catch (ItsException e) {
            Log.i(TAG, "Received error from camera service while checking device capabilities: "
                    + e);
        } catch (Exception e) {
            Log.i(TAG, "Exception: " + e);
        }

        return toBeTestedCameraIds;
    }

    // Get camera ids available for testing for device in
    // each state: folded and unfolded.
    protected void getCameraIdsForFoldableDevice() {
        boolean deviceFolded = mIsDeviceFolded;
        try {
            if (mIsDeviceFolded) {
                mToBeTestedCameraIdsFolded = getCameraIdsAvailableForTesting();
            } else {
                mToBeTestedCameraIdsUnfolded = getCameraIdsAvailableForTesting();
            }
        } catch (Exception e) {
            Log.i(TAG, "Exception: " + e);
        }
    }

    @Override
    public void showManualTestDialog(final DialogTestListItem test,
            final DialogTestListItem.TestCallback callback) {
        //Nothing todo for ITS
    }

    protected String testTitle(String cam, String scene) {
        return "Camera: " + cam + ", " + scene;
    }

    // CtsVerifier has a "Folded" toggle that selectively surfaces some tests.
    // To separate the tests in folded and unfolded states, CtsVerifier adds a [folded]
    // suffix to the test id in its internal database depending on the state of the "Folded"
    // toggle button. However, CameraITS has tests that it needs to persist across both folded
    // and unfolded states. Dual-mode test persistence (b/282804139) is handled by marking
    // test items as passInEitherMode and recording execution results under both display mode IDs.
    protected String testId(String cam, String scene) {
        return "Camera_ITS_" + cam + "_" + scene;
    }

    protected boolean isFoldableDevice() {
        Context context = this.getApplicationContext();
        return CameraUtils.isDeviceFoldable(context);
    }

    protected boolean isDeviceFolded() {
        return mIsDeviceFolded;
    }

    protected Set<Pair<String, String>> getUnavailablePhysicalCameras() throws ItsException {
        final LinkedBlockingQueue<Pair<String, String>> unavailablePhysicalCamEventQueue =
                new LinkedBlockingQueue<>();
        mCameraThread = new HandlerThread("ItsCameraThread");
        mCameraThread.start();
        mCameraHandler = new Handler(mCameraThread.getLooper());
        try {
            CameraManager.AvailabilityCallback ac = new CameraManager.AvailabilityCallback() {
                @Override
                public void onPhysicalCameraUnavailable(String cameraId, String physicalCameraId) {
                    unavailablePhysicalCamEventQueue.offer(new Pair<>(cameraId, physicalCameraId));
                }
            };
            mCameraManager.registerAvailabilityCallback(ac, mCameraHandler);
            Set<Pair<String, String>> unavailablePhysicalCameras =
                    new HashSet<Pair<String, String>>();
            Pair<String, String> candidatePhysicalIds =
                    unavailablePhysicalCamEventQueue.poll(AVAILABILITY_TIMEOUT_MS,
                    java.util.concurrent.TimeUnit.MILLISECONDS);
            while (candidatePhysicalIds != null) {
                unavailablePhysicalCameras.add(candidatePhysicalIds);
                candidatePhysicalIds =
                        unavailablePhysicalCamEventQueue.poll(AVAILABILITY_TIMEOUT_MS,
                        java.util.concurrent.TimeUnit.MILLISECONDS);
            }
            mCameraManager.unregisterAvailabilityCallback(ac);
            return unavailablePhysicalCameras;
        } catch (Exception e) {
            throw new ItsException("Exception: ", e);
        }
    }

    protected void setupItsTests(ArrayTestListAdapter adapter) {
        for (String cam : mToBeTestedCameraIds) {
            List<String> scenes = cam.contains(ItsUtils.CAMERA_ID_TOKENIZER)
                    ? mHiddenPhysicalCameraSceneIds : mSceneIds;
            for (String scene : scenes) {
                // Add camera and scene combinations in mAllScenes to avoid adding n/a scenes for
                // devices with sub-cameras.
                mAllScenes.add(new ResultKey(cam, scene));
                adapter.add(new DialogTestListItem(this,
                        testTitle(cam, scene),
                        testId(cam, scene)));
            }
            Log.d(TAG, "Total combinations to test on this device:" + mAllScenes.size());
        }
    }

    protected void setupItsTestsForFoldableDevice(ArrayTestListAdapter adapter) {
        Set<String> toBeTestedCameraIdsSet = new LinkedHashSet<>();
        if (mToBeTestedCameraIdsFolded != null) {
            toBeTestedCameraIdsSet.addAll(mToBeTestedCameraIdsFolded);
        }
        if (mToBeTestedCameraIdsUnfolded != null) {
            toBeTestedCameraIdsSet.addAll(mToBeTestedCameraIdsUnfolded);
        }
        if (toBeTestedCameraIdsSet.isEmpty()) {
            List<String> avail = getCameraIdsAvailableForTesting();
            if (avail != null) {
                toBeTestedCameraIdsSet.addAll(avail);
            }
        }

        for (String cam : toBeTestedCameraIdsSet) {
            List<String> scenes = cam.contains(ItsUtils.CAMERA_ID_TOKENIZER)
                    ? mHiddenPhysicalCameraSceneIds : mSceneIds;
            boolean passInEitherMode = !cam.contains(mPrimaryFrontCameraId);
            for (String scene : scenes) {
                // Add camera and scene combinations in mAllScenes to avoid adding n/a scenes for
                // devices with sub-cameras.
                if (!mAllScenes.contains(new ResultKey(cam, scene))) {
                    Log.i(TAG, "Adding cam_id: " + cam + " scene: " + scene);
                    mAllScenes.add(new ResultKey(cam, scene));
                    adapter.add(new DialogTestListItem(this,
                            testTitle(cam, scene),
                            testId(cam, scene),
                            passInEitherMode));
                }
                if (cam.contains(mPrimaryFrontCameraId)) {
                    String sceneFolded = scene + "_folded";
                    if (!mAllScenes.contains(new ResultKey(cam, sceneFolded))) {
                        Log.i(TAG, "Adding cam_id: " + cam + "scene: " + sceneFolded);
                        mAllScenes.add(new ResultKey(cam, sceneFolded));
                        adapter.add(new DialogTestListItem(this,
                                testTitle(cam, sceneFolded),
                                testId(cam, sceneFolded),
                                passInEitherMode));
                    }
                }
            }
        }
        Log.d(TAG, "Total combinations to test on this device:"
                + mAllScenes.size() + " folded? " + mIsDeviceFolded);
        if (mIsDeviceFolded) {
            mFoldedTestSetupDone = true;
        } else {
            mUnfoldedTestSetupDone = true;
        }
        Log.i(TAG, "mFoldedTestSetupDone: " + mFoldedTestSetupDone
                + " mUnfoldedTestSetupDone: " + mUnfoldedTestSetupDone);
        if (mFoldedTestSetupDone && mUnfoldedTestSetupDone) {
            Log.d(TAG, "Total combinations to test on this foldable "
                    + "device for both states:" + mAllScenes.size());
        }
        adapter.loadTestResults();
    }

    @Override
    protected void setupTests(ArrayTestListAdapter adapter) {
        mAdapter = adapter;
        if (mIsFoldableDevice) {
            if (mFoldedTestSetupDone && mUnfoldedTestSetupDone) {
                Log.i(TAG, "Set up is done");
            }
        } else {
            setupItsTests(adapter);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (mCameraManager == null) {
            showToast(R.string.no_camera_manager);
        } else {
            Log.d(TAG, "register ITS result receiver and command receiver");
            IntentFilter filter = new IntentFilter(ACTION_ITS_RESULT);
            registerReceiver(mResultsReceiver, filter, Context.RECEIVER_EXPORTED);
            filter = new IntentFilter(ACTION_ITS_DO_JCA_CAPTURE);
            filter.addAction(ACTION_ITS_DO_JCA_VIDEO_CAPTURE);
            registerReceiver(mCommandReceiver, filter, Context.RECEIVER_EXPORTED);
            mReceiverRegistered = true;
        }
    }

    @Override
    public void onDestroy() {
        Log.d(TAG, "unregister ITS result receiver");
        if (mReceiverRegistered) {
            unregisterReceiver(mResultsReceiver);
            unregisterReceiver(mCommandReceiver);
        }
        super.onDestroy();
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        setContentView(R.layout.its_main);
        setInfoResources(R.string.camera_its_test, R.string.camera_its_test_info, -1);
        setPassFailButtonClickListeners();
        // Changing folded state can incorrectly enable pass button
        ItsTestActivity.this.getPassButton().setEnabled(false);
    }

    /** Initializes the MPC requirements for the identified primary cameras. */
    private void initMpcRequirements() {
        // 1. Quick exit if no cameras exist
        if (mPrimaryRearCameraId == null && mPrimaryFrontCameraId == null) {
            Log.w(TAG, "No primary cameras identified. Skipping MPC requirement initialization.");
            return;
        }

        // 2. Initialize or reset requirements
        mFrontJpegLatencyReq =
                resetRequirement(mFrontJpegLatencyReq, Requirements.addR7_5__H_1_5_1()::to);
        mRearJpegLatencyReq =
                resetRequirement(mRearJpegLatencyReq, Requirements.addR7_5__H_1_5_2()::to);
        mFrontLaunchLatencyReq =
                resetRequirement(mFrontLaunchLatencyReq, Requirements.addR7_5__H_1_6_1()::to);
        mRearLaunchLatencyReq =
                resetRequirement(mRearLaunchLatencyReq, Requirements.addR7_5__H_1_6_2()::to);

        if (ItsUtils.isAtLeastV()) {
            mFrontUltraHdrReq =
                    resetRequirement(mFrontUltraHdrReq, Requirements.addR7_5__H_1_20_1()::to);
            mRearUltraHdrReq =
                    resetRequirement(mRearUltraHdrReq, Requirements.addR7_5__H_1_20_2()::to);
        }

        // 3. Apply failure values for missing hardware
        if (mPrimaryRearCameraId == null) {
            applyMissingCameraFailures(CameraMetadata.LENS_FACING_BACK);
        }
        if (mPrimaryFrontCameraId == null) {
            applyMissingCameraFailures(CameraMetadata.LENS_FACING_FRONT);
        }
    }

    /** Helper to initialize/re-initialize a requirement if needed */
    private <T extends Requirement> T resetRequirement(
            T req, Function<PerformanceClassEvaluator, T> to) {
        return (req == null || req.hasBeenSubmitted()) ? to.apply(mPce) : req;
    }

    /** Centralized logic for marking a camera as non-compliant due to absence */
    private void applyMissingCameraFailures(int lensFacing) {
        switch (lensFacing) {
            case CameraMetadata.LENS_FACING_FRONT -> {
                if (mFrontJpegLatencyReq != null) {
                    mFrontJpegLatencyReq.setLatencyMs(Float.MAX_VALUE);
                }
                if (mFrontLaunchLatencyReq != null) {
                    mFrontLaunchLatencyReq.setLatencyMs(Float.MAX_VALUE);
                }
                if (mFrontUltraHdrReq != null) {
                    mFrontUltraHdrReq.setUltraHdrSupported(false);
                }
            }
            case CameraMetadata.LENS_FACING_BACK -> {
                if (mRearJpegLatencyReq != null) {
                    mRearJpegLatencyReq.setLatencyMs(Float.MAX_VALUE);
                }
                if (mRearLaunchLatencyReq != null) {
                    mRearLaunchLatencyReq.setLatencyMs(Float.MAX_VALUE);
                }
                if (mRearUltraHdrReq != null) {
                    mRearUltraHdrReq.setUltraHdrSupported(false);
                }
            }
            default -> {
                throw new IllegalArgumentException("Invalid lens facing " + lensFacing);
            }
        }
    }

    @Override
    public void handleActivityResult(int requestCode, int resultCode, Intent data) {
        Logt.i(TAG, "request code: " + requestCode + ", result code: " + resultCode);
        if (requestCode == REQUEST_IMAGE_CAPTURE || requestCode == REQUEST_VIDEO_CAPTURE) {
            if (resultCode != RESULT_OK) {
                Logt.e(TAG, "Capture failed!");
            }
            if (requestCode == REQUEST_IMAGE_CAPTURE) {
                Logt.i(TAG, "Result data: " + data.getStringArrayListExtra(
                        MediaStore.EXTRA_OUTPUT).toString());
                ArrayList<String> jcaCapturePaths = new ArrayList<String>();
                ArrayList<String> jcaCaptureUris = new ArrayList<String>();
                DateTimeFormatter formatter = DateTimeFormatter.ofPattern(
                        JCA_DATE_TIME_TAG).withZone(ZoneId.systemDefault());
                String timestamp = formatter.format(Instant.now());
                int i = 0;
                for (String intentUri : data.getStringArrayListExtra(MediaStore.EXTRA_OUTPUT)) {
                    jcaCaptureUris.add(intentUri);
                    Uri uri = Uri.parse(intentUri);
                    try {
                        Path imagePath = copyImageFromUri(
                                uri, "ITS_JCA_" + i + "_" + timestamp + ".jpg");
                        jcaCapturePaths.add(imagePath.toString());
                    } catch (FileNotFoundException e) {
                        Logt.e(TAG, "File not found from uri: " + e);
                        return;
                    } catch (IOException e) {
                        Logt.e(TAG, "Error copying file from uri: " + e);
                        return;
                    }
                    i++;
                }
                Intent serviceIntent = new Intent(this, ItsService.class);
                serviceIntent.putExtra(JCA_CAPTURE_PATHS_TAG, jcaCapturePaths);
                serviceIntent.putExtra(JCA_CAPTURE_URIS_TAG, jcaCaptureUris);
                serviceIntent.putExtra(JCA_CAPTURE_STATUS_TAG, resultCode);
                startService(serviceIntent);
            }
            if (requestCode == REQUEST_VIDEO_CAPTURE) {
                Intent serviceIntent = new Intent(this, ItsService.class);
                serviceIntent.putExtra(JCA_VIDEO_PATH_TAG, mJcaCapturePath);
                serviceIntent.putExtra(JCA_CAPTURE_STATUS_TAG, resultCode);
                startService(serviceIntent);
            }

        } else {
            super.handleActivityResult(requestCode, resultCode, data);
        }
    }

    private void doJcaCapture() {
        Intent takePictureIntent = new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
        takePictureIntent.setComponent(new ComponentName(
                JCA_PACKAGE_NAME, JCA_PACKAGE_NAME + "." + JCA_ACTIVITY_NAME));
        takePictureIntent.putExtra(JCA_DEBUG_MODE_KEY, true);
        try {
            startActivityForResult(takePictureIntent, REQUEST_IMAGE_CAPTURE);
        } catch (ActivityNotFoundException e) {
            Logt.e(TAG, "Error starting image capture intent activity: " + e);
        }
    }

    private Path copyImageFromUri(Uri uri, String name)
            throws FileNotFoundException, IOException {
        ParcelFileDescriptor parcelFileDescriptor =
                getContentResolver().openFileDescriptor(uri, "r");
        FileDescriptor fileDescriptor = parcelFileDescriptor.getFileDescriptor();
        FileInputStream inputStream = new FileInputStream(fileDescriptor);
        File imageDir = new File(this.getExternalFilesDir(null), JCA_FILES_CHILD_PATHNAME);
        imageDir.mkdirs();
        if (!imageDir.exists()) {
            throw new IOException("Could not create image directory");
        }
        Path imagePath = new File(imageDir, name).toPath();
        Files.copy(inputStream, imagePath, StandardCopyOption.REPLACE_EXISTING);
        return imagePath;
    }

    private void doJcaVideoCapture() {
        Intent takeVideoIntent = new Intent(MediaStore.ACTION_VIDEO_CAPTURE);
        File videoDir = new File(this.getExternalFilesDir(null), JCA_VIDEO_FILES_CHILD_PATHNAME);
        videoDir.mkdirs();
        if (!videoDir.exists()) {
            Logt.e(TAG, "Could not create video directory");
            return;
        }
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(JCA_DATE_TIME_TAG)
                .withZone(ZoneId.systemDefault());
        String timestamp = formatter.format(Instant.now());
        File videoFile = new File(videoDir, "ITS_JCA_" + timestamp + ".mp4");
        Logt.i(TAG, "file path: " + videoFile.toString());
        mJcaCapturePath = videoFile.toString();
        Uri videoUri = FileProvider.getUriForFile(
                this,
                "com.android.cts.verifier.managedprovisioning.fileprovider",
                videoFile);
        takeVideoIntent.putExtra(MediaStore.EXTRA_OUTPUT, videoUri);
        takeVideoIntent.setComponent(new ComponentName(
                JCA_PACKAGE_NAME, JCA_PACKAGE_NAME + "." + JCA_ACTIVITY_NAME));
        takeVideoIntent.setFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        try {
            startActivityForResult(takeVideoIntent, REQUEST_VIDEO_CAPTURE);
        } catch (ActivityNotFoundException e) {
            Logt.e(TAG, "Error starting video capture intent activity: " + e);
        }
    }

    private void addSubTestsToDetails(
            List<TestResultHistory.TestDetails> testDetails, String summaryPath) {
        BufferedReader reader = null;
        try {
            reader = new BufferedReader(new FileReader(summaryPath));
            String line;
            while ((line = reader.readLine()) != null) {
                // Parse lines like "PASS  test_jitter.py" or "FAIL  test_metadata.py"
                Log.i(TAG, "line: " + line);
                String[] parts = line.trim().split("\\s+");
                if (parts.length >= 2) {
                    String status = parts[0];
                    String testName = parts[1];
                    if (status.equals("PASS") || status.equals("FAIL") || status.equals("SKIP")) {
                        testDetails.add(new TestResultHistory.TestDetails(testName, status));
                        Log.i(TAG, "Added test detail: " + testName + " result: " + status);
                    } else {
                        Log.i(TAG, "Skipping line, status not PASS/FAIL/SKIP: " + line);
                    }
                } else {
                    Log.i(TAG, "Skipping line, malformed: " + line);
                }
            }
        } catch (IOException e) {
            Log.e(TAG, "Error reading summary file for details: " + summaryPath, e);
        } finally {
            if (reader != null) {
                try {
                    reader.close();
                } catch (IOException e) {
                    // ignore
                }
            }
        }
    }

    protected void setTestResult(String testName, int result, String testDetails,
            TestResultHistoryCollection historyCollection) {
        // Bundle result in an intent to feed into handleLaunchTestResult
        Intent resultIntent = new Intent();
        TestResult.addResultData(resultIntent, result, testName, testDetails,
                /* reportLog */ null, historyCollection);
        handleLaunchTestResult(RESULT_OK, resultIntent);
        if (mCurrentTestPosition + 1 < mAdapter.getCount()) {
            getListView().smoothScrollToPosition(mCurrentTestPosition + 1);
        }
    }

    private void sleep(int seconds) {
        try {
            TimeUnit.SECONDS.sleep(seconds);
        } catch (InterruptedException e) {
            Log.e(TAG, "Error in thread sleep", e);
        }
    }
}

/*
 * Copyright (C) 2022 The Android Open Source Project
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

package android.media.decoder.cts;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.res.AssetFileDescriptor;
import android.media.MediaCodec;
import android.media.MediaCodec.BufferInfo;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.cts.MediaHeavyPresubmitTest;
import android.media.cts.TestArgs;
import android.os.Bundle;
import android.platform.test.annotations.AppModeFull;
import android.util.Log;
import android.view.Surface;

import com.android.compatibility.common.util.ApiTest;
import com.android.compatibility.common.util.CddTest;
import com.android.compatibility.common.util.MediaUtils;
import com.android.compatibility.common.util.Preconditions;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@MediaHeavyPresubmitTest
@AppModeFull(reason = "There should be no instant apps specific behavior related to decoders")
@RunWith(Parameterized.class)
public class HDRDecoderTest extends HDRDecoderTestBase {
    private static final String TAG = "HDRDecoderTest";

    @Parameterized.Parameter(0)
    public String mCodecName;

    @Parameterized.Parameter(1)
    public String mTestId;

    @Parameterized.Parameter(2)
    public String mMediaType;

    @Parameterized.Parameter(3)
    public String mInputFile;

    @Parameterized.Parameter(4)
    public String mHdrStaticInfo;

    @Parameterized.Parameter(5)
    public String[] mHdrDynamicInfo;

    @Parameterized.Parameter(6)
    public boolean mMetaDataInContainer;

    private boolean mIsPass = true;

    private StringBuilder mMessage = new StringBuilder();

    private static int getHdrProfile(String mediaType, boolean dynamic) {
        int profile = 0;
        if (MediaFormat.MIMETYPE_VIDEO_HEVC.equals(mediaType)) {
            profile = dynamic ? MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
                              : MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10;
        } else if (MediaFormat.MIMETYPE_VIDEO_VP9.equals(mediaType)) {
            profile = dynamic ? MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus
                              : MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR;
        } else if (MediaFormat.MIMETYPE_VIDEO_AV1.equals(mediaType)) {
            profile = dynamic ? MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus
                              : MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10;
        } else {
            Log.e(TAG, "Unsupported mediaType " + mediaType);
        }
        return profile;
    }

    private static List<Object[]> prepareParamList(List<Object[]> exhaustiveArgsList) {
        final List<Object[]> argsList = new ArrayList<>();
        int argLength = exhaustiveArgsList.get(0).length;
        for (Object[] arg : exhaustiveArgsList) {
            String mediaType = (String) arg[0];
            boolean dynamic = (String[]) arg[3] != null;

            MediaFormat format = new MediaFormat();
            format.setString(MediaFormat.KEY_MIME, mediaType);
            format.setInteger(MediaFormat.KEY_PROFILE, getHdrProfile(mediaType, dynamic));

            String[] decoderNames = MediaUtils.getDecoderNames(format);

            for (String decoder : decoderNames) {
                if (TestArgs.shouldSkipCodec(decoder)) {
                    continue;
                }
                Object[] testArgs = new Object[argLength + 2];
                testArgs[0] = decoder;
                testArgs[1] = dynamic ? "dynamic" : "static";
                System.arraycopy(arg, 0, testArgs, 2, argLength);
                argsList.add(testArgs);
            }
        }
        return argsList;
    }

    /**
     * Parameter Map:
     * 0: mCodecName
     * 1: mTestId
     * 2: mMediaType
     */
    @Parameterized.Parameters(name = "{0}_{1}_{2}")
    public static Collection<Object[]> input() {
        final List<Object[]> exhaustiveArgsList = Arrays.asList(new Object[][] {
                {MediaFormat.MIMETYPE_VIDEO_AV1, AV1_HDR_RES, AV1_HDR_STATIC_INFO, null, false},
                {MediaFormat.MIMETYPE_VIDEO_HEVC, H265_HDR10_RES, H265_HDR10_STATIC_INFO, null,
                        false},
                {MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HDR_RES, VP9_HDR_STATIC_INFO, null, true},
                {MediaFormat.MIMETYPE_VIDEO_HEVC, H265_HDR10PLUS_RES, H265_HDR10PLUS_STATIC_INFO,
                        H265_HDR10PLUS_DYNAMIC_INFO, false},
                {MediaFormat.MIMETYPE_VIDEO_VP9, VP9_HDR10PLUS_RES, VP9_HDR10PLUS_STATIC_INFO,
                        VP9_HDR10PLUS_DYNAMIC_INFO, true},
        });

        return prepareParamList(exhaustiveArgsList);
    }

    private void verifyHdrMetadata(String reason, MediaFormat format, String key, String pattern) {
        ByteBuffer testBuffer = format.getByteBuffer(key, null);
        if (testBuffer == null || testBuffer.remaining() <= 0) {
            mIsPass = false;
            mMessage.append(reason + ": empty or null \n");
            return;
        }
        ByteBuffer refBuffer = ByteBuffer.wrap(loadByteArrayFromString(pattern));
        if (!refBuffer.equals(testBuffer)) {
            mIsPass = false;
            mMessage.append(reason + ": mismatch \n");
            return;
        }
    }

    @CddTest(requirements = {"5.3.5/C-3-1", "5.3.7/C-4-1", "5.3.9/C-3-1"})
    @ApiTest(apis = {"android.media.MediaFormat#KEY_HDR_STATIC_INFO",
                     "android.media.MediaFormat#KEY_HDR10_PLUS_INFO"})
    @Test
    public void testHdrMetadata() throws Exception {
        AssetFileDescriptor infd = null;
        final boolean dynamic = mHdrDynamicInfo != null;

        Preconditions.assertTestFileExists(MEDIA_DIR + mInputFile);

        mExtractor.setDataSource(MEDIA_DIR + mInputFile);

        MediaFormat format = null;
        int trackIndex = -1;
        for (int i = 0; i < mExtractor.getTrackCount(); i++) {
            format = mExtractor.getTrackFormat(i);
            if (format.getString(MediaFormat.KEY_MIME).startsWith("video/")) {
                trackIndex = i;
                break;
            }
        }

        assertTrue("Extractor failed to extract video track", format != null && trackIndex >= 0);
        if (mMetaDataInContainer) {
            verifyHdrMetadata("Extractor failed to extract static info", format,
                    MediaFormat.KEY_HDR_STATIC_INFO, mHdrStaticInfo);
            assertTrue(mMessage.toString(), mIsPass);
        }

        mExtractor.selectTrack(trackIndex);
        Log.v(TAG, "format " + format);

        String mime = format.getString(MediaFormat.KEY_MIME);
        format.setInteger(MediaFormat.KEY_PROFILE, getHdrProfile(mime, dynamic));

        final Surface surface = getActivity().getSurfaceHolder().getSurface();

        Log.d(TAG, "Testing candicate decoder " + mCodecName);
        CountDownLatch latch = new CountDownLatch(1);
        mExtractor.seekTo(0, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

        mDecoder = MediaCodec.createByCodecName(mCodecName);
        mDecoder.setCallback(new MediaCodec.Callback() {
            boolean mInputEOS;
            boolean mOutputEOS;
            int mInputCount;
            int mOutputCount;

            @Override
            public void onOutputBufferAvailable(MediaCodec codec, int index, BufferInfo info) {
                if (info.size > 0) {
                    MediaFormat bufferFormat = codec.getOutputFormat(index);
                    Log.i(TAG, "got output buffer: format " + bufferFormat);

                    verifyHdrMetadata("Output buffer format has wrong hdr static info",
                            bufferFormat, MediaFormat.KEY_HDR_STATIC_INFO, mHdrStaticInfo);
                    if (dynamic) {
                        verifyHdrMetadata("Output buffer format has wrong hdr10+ info",
                                bufferFormat, MediaFormat.KEY_HDR10_PLUS_INFO,
                                mHdrDynamicInfo[mOutputCount]);
                    }
                    mOutputCount++;
                }
                codec.releaseOutputBuffer(index, true);
                if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                    mOutputEOS = true;
                    if (mInputCount != mOutputCount) {
                        mIsPass = false;
                        mMessage.append(String.format(
                                "Decoder input count %d, output count %d are not identical\n",
                                mInputCount, mOutputCount));
                    }
                }
                if (mOutputEOS || !mIsPass) {
                    latch.countDown();
                }
            }

            @Override
            public void onInputBufferAvailable(MediaCodec codec, int index) {
                // keep queuing until input EOS.
                if (mInputEOS) {
                    return;
                }

                ByteBuffer inputBuffer = codec.getInputBuffer(index);
                int size = mExtractor.readSampleData(inputBuffer, 0);
                long timestamp = mExtractor.getSampleTime();
                boolean hasSamples = mExtractor.advance();

                if (dynamic) {
                    if (mMetaDataInContainer) {
                        final Bundle params = new Bundle();
                        // TODO: extractor currently doesn't extract the dynamic metadata.
                        // Send in the test pattern for now to test the metadata propagation.
                        byte[] info = loadByteArrayFromString(mHdrDynamicInfo[mInputCount]);
                        params.putByteArray(MediaFormat.KEY_HDR10_PLUS_INFO, info);
                        codec.setParameters(params);
                    }
                    if ((mInputCount + 1) >= mHdrDynamicInfo.length) {
                        mInputEOS = true;
                    }
                } else {
                    mInputEOS = true;
                }
                mInputCount++;
                int flags = (mInputEOS || !hasSamples) ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0;
                codec.queueInputBuffer(index, 0, size, timestamp, flags);
            }

            @Override
            public void onError(MediaCodec codec, MediaCodec.CodecException e) {
                Log.e(TAG, "got codec exception", e);
            }

            @Override
            public void onOutputFormatChanged(MediaCodec codec, MediaFormat format) {
                Log.i(TAG, "got output format: " + format);
                verifyHdrMetadata("Output format has wrong static info", format,
                        MediaFormat.KEY_HDR_STATIC_INFO, mHdrStaticInfo);
            }
        });
        mDecoder.configure(format, surface, null /*crypto*/, 0 /*flags*/);
        mDecoder.start();
        try {
            assertTrue(latch.await(2000, TimeUnit.MILLISECONDS));
        } catch (InterruptedException e) {
            fail("playback interrupted");
        }
        mDecoder.stop();
        assertTrue("Test encountered following errors: " + mMessage, mIsPass);
    }
}

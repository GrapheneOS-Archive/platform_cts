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

package android.mediav2.common.cts;

import static android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM;
import static android.mediav2.common.cts.MuxerUtils.getMuxerFormatsListForMediaType;
import static android.mediav2.common.cts.MuxerUtils.getTempFilePath;
import static android.mediav2.common.cts.MuxerUtils.muxOutput;
import static android.mediav2.common.cts.MuxerUtils.muxerFormatToString;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.media.MediaCodec;
import android.media.MediaCodecList;
import android.media.MediaFormat;

import org.junit.After;
import org.junit.Assume;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Wrapper class for testing HDR support in video encoder components
 */
public class HDREncoderTestBase extends CodecEncoderTestBase {
    private static final String LOG_TAG = HDREncoderTestBase.class.getSimpleName();

    private ByteBuffer mHdrStaticInfo;
    private Map<Long, String> mHdrDynamicInfo;
    private ArrayList<Long> mTotalMetadataQueued;
    private Map<Long, String> mHdrDynamicInfoReceived;
    private final ArrayList<String> mTmpFiles = new ArrayList<>();

    public HDREncoderTestBase(String encoderName, String mediaType,
            EncoderConfigParams encCfgParams, String allTestParams) {
        super(encoderName, mediaType, new EncoderConfigParams[]{encCfgParams}, allTestParams);
    }

    @After
    public void tearDownHDREncoderTestBase() {
        for (String tmpFile : mTmpFiles) {
            File tmp = new File(tmpFile);
            if (tmp.exists()) assertTrue("unable to delete file " + tmpFile, tmp.delete());
        }
        mTmpFiles.clear();
    }

    private String getMetadataForPts(Map<Long, String> dynamicInfoList, Long pts) {
        final int roundToleranceUs = 10;
        if (dynamicInfoList.containsKey(pts)) return dynamicInfoList.get(pts);
        for (Map.Entry<Long, String> entry : dynamicInfoList.entrySet()) {
            Long keyPts = entry.getKey();
            if (Math.abs(keyPts - pts) < roundToleranceUs) return entry.getValue();
        }
        return null;
    }

    public void resetContext(boolean isAsync, boolean signalEOSWithLastFrame) {
        if (mTotalMetadataQueued != null) mTotalMetadataQueued.clear();
        if (mHdrDynamicInfoReceived != null) mHdrDynamicInfoReceived.clear();
        super.resetContext(isAsync, signalEOSWithLastFrame);
    }

    protected void enqueueInput(int bufferIndex) {
        if (mHdrDynamicInfo != null) {
            long pts = mInputOffsetPts + mInputCount * 1000000L / mActiveEncCfg.mFrameRate;
            String info = getMetadataForPts(mHdrDynamicInfo, pts);
            if (info != null) {
                insertHdrDynamicInfo(
                        MediaFormat.KEY_HDR10_PLUS_INFO, loadByteArrayFromString(info));
                mTotalMetadataQueued.add(pts);
            }
        }
        super.enqueueInput(bufferIndex);
    }

    protected void dequeueOutput(int bufferIndex, MediaCodec.BufferInfo info) {
        if (mHdrDynamicInfo != null) {
            if (info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                MediaFormat outFormat = mCodec.getOutputFormat(bufferIndex);
                ByteBuffer metadataBuff =
                        outFormat.getByteBuffer(MediaFormat.KEY_HDR10_PLUS_INFO, null);
                if (metadataBuff != null) {
                    byte[] bytes = new byte[metadataBuff.remaining()];
                    metadataBuff.get(bytes);
                    mHdrDynamicInfoReceived.put(info.presentationTimeUs,
                            byteArrayToHexString(bytes));
                }
            }
        }
        super.dequeueOutput(bufferIndex, info);
    }

    public void validateHDRInfo(String hdrStaticInfo, Map<Long, String> hdrDynamicInfo)
            throws IOException, InterruptedException {
        mHdrStaticInfo = hdrStaticInfo != null
                ? ByteBuffer.wrap(loadByteArrayFromString(hdrStaticInfo)) : null;
        mHdrDynamicInfo = hdrDynamicInfo;

        MediaFormat format = mActiveEncCfg.getFormat();
        if (mHdrStaticInfo != null) {
            format.setByteBuffer(MediaFormat.KEY_HDR_STATIC_INFO, mHdrStaticInfo);
        }
        ArrayList<MediaFormat> formats = new ArrayList<>();
        formats.add(format);
        Assume.assumeTrue(mCodecName + " does not support HDR10/HDR10+ profile "
                + mActiveEncCfg.mProfile, areFormatsSupported(mCodecName, mMediaType, formats));
        Assume.assumeTrue(mCodecName + " does not support color format COLOR_FormatYUVP010",
                hasSupportForColorFormat(mCodecName, mMediaType, mActiveEncCfg.mColorFormat));

        setUpSource(mActiveRawRes.mFileName);

        int[] muxerFormats = getMuxerFormatsListForMediaType(mMediaType);
        assertTrue("no muxers available for media Type : " + mMediaType + "\n" + mTestConfig
                        + mTestEnv, muxerFormats.length > 0);
        int frameLimit = 4;
        if (mHdrDynamicInfo != null) {
            mTotalMetadataQueued = new ArrayList<>();
            mHdrDynamicInfoReceived = new HashMap<>();
            Long lastHdr10PlusFramePts =
                    Collections.max(mHdrDynamicInfo.entrySet(), Map.Entry.comparingByKey())
                            .getKey();
            frameLimit = (int) (lastHdr10PlusFramePts * mActiveEncCfg.mFrameRate / 1000000L) + 10;
        }
        // WebM writers in pre-U versions suffered from a race condition that MAY result in last
        // few frames to be omitted from the final muxed output. If 1 to 2 frames were encoded and
        // muxed, it is possible that writer does not write any frame and closes the file. For
        // details refer b/267933226. This was fixed. But, as muxer is not a mainline module, this
        // fix may not be present on older revisions. To avoid faiures on older revisions, encode
        // 10 frames and mux.
        if (IS_BEFORE_U && IntStream.of(muxerFormats).anyMatch(x -> x == MUXER_OUTPUT_WEBM)) {
            frameLimit = Math.max(frameLimit, 10);
        }
        int framesInRawResource =
                mInputData.length / getVideoFrameSize(mActiveRawRes.mWidth, mActiveRawRes.mHeight,
                        mActiveRawRes.mColorFormat);
        assertTrue("HDR info tests require input file with at least " + frameLimit + " frames. "
                + mActiveRawRes.mFileName + " has " + framesInRawResource + " frames. \n"
                + mTestConfig + mTestEnv, frameLimit <= framesInRawResource);

        mOutputBuff = new OutputManager();
        mSaveToMem = true;
        mMuxOutput = false;
        mCodec = MediaCodec.createByCodecName(mCodecName);
        configureCodec(format, true, true, true);
        mCodec.start();
        doWork(frameLimit);
        queueEOS();
        waitForAllOutputs();

        MediaFormat outFormat = mCodec.getOutputFormat();

        mCodec.stop();
        mCodec.release();

        // verify if the out fmt contains HDR Static info as expected
        if (mHdrStaticInfo != null) {
            validateHDRInfo(outFormat, MediaFormat.KEY_HDR_STATIC_INFO, mHdrStaticInfo, -1L);
        }

        // verify if the out fmt contains HDR Dynamic info as expected
        if (mHdrDynamicInfo != null) {
            assertEquals("Test did not queue metadata of all frames", mHdrDynamicInfo.size(),
                    mTotalMetadataQueued.size());
            for (Map.Entry<Long, String> entry : mHdrDynamicInfo.entrySet()) {
                Long pts = entry.getKey();
                if (mMediaType.equals(MediaFormat.MIMETYPE_VIDEO_VP9)) {
                   assertTrue("At timestamp : " + pts
                       + " application queued hdr10+ metadata, during dequeue application"
                       + " did not receive it in output format\n"
                       + mTestConfig + mTestEnv, mHdrDynamicInfoReceived.containsKey(pts));
                }
                if (mHdrDynamicInfoReceived.containsKey(pts)) {
                    ByteBuffer hdrInfoRef =
                            ByteBuffer.wrap(loadByteArrayFromString(entry.getValue()));
                    ByteBuffer hdrInfoTest = ByteBuffer.wrap(
                            loadByteArrayFromString(mHdrDynamicInfoReceived.get(pts)));
                    validateHDRInfo(MediaFormat.KEY_HDR10_PLUS_INFO, hdrInfoRef, hdrInfoTest, pts);
                }
            }
        }

        MediaCodecList codecList = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        String decoder = codecList.findDecoderForFormat(outFormat);
        assertNotNull("Device advertises support for encoding " + outFormat + " but not "
                + "decoding it \n" +  mTestConfig + mTestEnv, decoder);

        Map<Long, String> hdrDynamicInfoStream = mHdrDynamicInfo;
        if (FIRST_SDK_IS_AT_LEAST_V && mHdrDynamicInfo != null) {
            mHdrDynamicInfoReceived.putAll(mHdrDynamicInfo);
            hdrDynamicInfoStream = mHdrDynamicInfoReceived;
        }

        // write the output with all muxers and verify if the muxed file contains HDR metadata as
        // expected
        for (int muxFormat : muxerFormats) {
            String tmpPath = getTempFilePath((mActiveEncCfg.mInputBitDepth == 10) ? "10bit" : "");
            mTmpFiles.add(tmpPath);
            muxOutput(tmpPath, muxFormat, outFormat, mOutputBuff.getBuffer(), mInfoList);
            String testParamsExtended =
                    String.format("\nTest Parameters Extended :- [ muxer format: %s, file: %s ]",
                            muxerFormatToString(muxFormat), tmpPath);
            HDRDecoderTestBase decoderTest = new HDRDecoderTestBase(
                    decoder, mMediaType, tmpPath, mAllTestParams + testParamsExtended);
            decoderTest.setUpCodecDecoderTestBase();
            decoderTest.setUpCodecTestBase();
            decoderTest.validateHDRInfo(hdrStaticInfo, hdrStaticInfo, hdrDynamicInfoStream,
                    hdrDynamicInfoStream);
            if (HDR_INFO_IN_BITSTREAM_CODECS.contains(mMediaType)) {
                decoderTest.validateHDRInfo(hdrStaticInfo, null, hdrDynamicInfoStream, null);
            }
        }
    }
}

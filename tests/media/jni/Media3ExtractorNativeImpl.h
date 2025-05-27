/*
 * Copyright (C) 2025 The Android Open Source Project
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

#ifndef MEDIACTSNATIVE_MEDIA3_EXTRACTOR_NATIVE_IMPL_H
#define MEDIACTSNATIVE_MEDIA3_EXTRACTOR_NATIVE_IMPL_H

#include <string>
#include <jni.h>
#include <log/log.h>

#include "media/NdkMediaExtractor.h"
#include "media/NdkMediaFormat.h"

class Media3ExtractorNativeImpl {
public:
    Media3ExtractorNativeImpl(JNIEnv* env) : mClazz_{nullptr}, mInstance_{nullptr} {
        bool result = initialize(env);
        if (!result) {
            ALOGD("failed to initialize Media3ExtractorNativeImpl");
        }
    }
    ~Media3ExtractorNativeImpl() = default;

    jboolean advance(JNIEnv* env);
    void deleteExtractor(JNIEnv* env);
    jint getSampleFlags(JNIEnv* env);
    jlong getSampleSize(JNIEnv* env);
    jlong getSampleTime(JNIEnv* env);
    jint getSampleTrackIndex(JNIEnv* env);
    jint getTrackCount(JNIEnv* env);
    AMediaFormat* getTrackFormat(JNIEnv* env, jint index);
    jint readSampleData(JNIEnv* env, jobject buffer, jint offset);
    void seekTo(JNIEnv* env, jlong timeUs, jint mode);
    jboolean selectTrack(JNIEnv* env, jint index);
    jboolean setDataSource(JNIEnv* env, jstring path);
    jboolean unselectTrack(JNIEnv* env, jint index);

private:
    jclass mClazz_;
    jobject mInstance_;

    bool initialize(JNIEnv* env);
    bool isOk(JNIEnv* env);
};

class MediaExtractorProvider {
public:
    enum ExtractorType { FRAMEWORK, MEDIA3, UNDEFINED };

    MediaExtractorProvider(JNIEnv* env, ExtractorType type)
          : mEnv{env}, mFrameworkExtractor{nullptr}, mMedia3Extractor{nullptr}, mType(type) {
        if (mType == FRAMEWORK) {
            mFrameworkExtractor = AMediaExtractor_new();
        } else if (mType == MEDIA3) {
            mMedia3Extractor = new Media3ExtractorNativeImpl(mEnv);
        }
    }

    ~MediaExtractorProvider() {
        if (mFrameworkExtractor != nullptr) {
            AMediaExtractor_delete(mFrameworkExtractor);
            mFrameworkExtractor = nullptr;
        }
        if (mMedia3Extractor != nullptr) {
            mMedia3Extractor->deleteExtractor(mEnv);
            delete mMedia3Extractor;
            mMedia3Extractor = nullptr;
        }
    }

    JNIEnv* getJNIEnv() { return mEnv; }
    AMediaExtractor* getFrameworkExtractor() { return mFrameworkExtractor; }
    Media3ExtractorNativeImpl* getMedia3Extractor() { return mMedia3Extractor; }
    ExtractorType getExtractorType() { return mType; }

private:
    JNIEnv* mEnv;
    AMediaExtractor* mFrameworkExtractor;
    Media3ExtractorNativeImpl* mMedia3Extractor;
    ExtractorType mType;
};

extern MediaExtractorProvider* MediaExtractor_new(JNIEnv* env);
extern media_status_t MediaExtractor_delete(MediaExtractorProvider*);
extern media_status_t MediaExtractor_setDataSourceFd(MediaExtractorProvider* extractor, int fd,
                                                     off64_t offset, off64_t length,
                                                     const char* path);
extern size_t MediaExtractor_getTrackCount(MediaExtractorProvider*);
extern AMediaFormat* MediaExtractor_getTrackFormat(MediaExtractorProvider*, size_t idx);
extern media_status_t MediaExtractor_selectTrack(MediaExtractorProvider*, size_t idx);
extern media_status_t MediaExtractor_unselectTrack(MediaExtractorProvider*, size_t idx);
extern ssize_t MediaExtractor_readSampleData(MediaExtractorProvider*, uint8_t* buffer,
                                             size_t capacity);
extern uint32_t MediaExtractor_getSampleFlags(MediaExtractorProvider*);
extern int MediaExtractor_getSampleTrackIndex(MediaExtractorProvider*);
extern int64_t MediaExtractor_getSampleTime(MediaExtractorProvider*);
extern bool MediaExtractor_advance(MediaExtractorProvider*);
extern media_status_t MediaExtractor_seekTo(MediaExtractorProvider*, int64_t seekPosUs,
                                            SeekMode mode);
extern ssize_t MediaExtractor_getSampleSize(MediaExtractorProvider*);

#endif // MEDIACTSNATIVE_MEDIA3_EXTRACTOR_NATIVE_IMPL_H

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

//#define LOG_NDEBUG 0
#define LOG_TAG "Media3ExtractorNativeImpl"

#include "Media3ExtractorNativeImpl.h"
#include "NativeMediaCommon.h"

std::string getStaticString(JNIEnv* env, jclass clazz, const char* name) {
    std::string val = "";
    jfieldID fieldID = env->GetStaticFieldID(clazz, name, "Ljava/lang/String;");
    NO_EXCEPTION_OR_RET_VAL(env, val)
    NOT_NULL_OR_RET_VAL(fieldID, val)
    jstring jVal = static_cast<jstring>(env->GetStaticObjectField(clazz, fieldID));
    NO_EXCEPTION_OR_RET_VAL(env, val)
    NOT_NULL_OR_RET_VAL(jVal, val)
    if (jVal != nullptr) {
        const char* cVal = env->GetStringUTFChars(jVal, nullptr);
        val = std::string(cVal);
        env->ReleaseStringUTFChars(jVal, cVal);
        env->DeleteLocalRef(jVal);
    }
    return val;
}

const std::string& getExtTypeSel(JNIEnv* env) {
    [[clang::no_destroy]] static const std::string sExtTypeSel = [&]() {
        std::string val = "";
        jclass clazz = env->FindClass("android/mediav2/common/cts/CodecTestBase");
        if (!JniExceptionCheckAndClear(env) && clazz != nullptr) {
            val = getStaticString(env, clazz, "extractorTypeSel");
        }
        if (clazz != nullptr) env->DeleteLocalRef(clazz);
        if (val == "") val = "framework";
        return val;
    }();
    return sExtTypeSel;
}

const std::string& getTokenSeparator(JNIEnv* env, jclass clazz) {
    [[clang::no_destroy]] static const std::string sTokenSeparator(
            getStaticString(env, clazz, "TOKEN_SEPARATOR"));
    return sTokenSeparator;
}

bool Media3ExtractorNativeImpl::initialize(JNIEnv* env) {
    NOT_NULL_OR_RET_VAL(env, false)
    jclass clazz = env->FindClass("androidx/media3/exoplayer/MediaExtractorCompat");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(clazz, false)
    jclass clazz_ = env->FindClass("android/mediav2/common/cts/CodecTestBase");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(clazz_, false)
    jmethodID staticMethodID =
            env->GetStaticMethodID(clazz_, "getContext", "()Landroid/content/Context;");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(staticMethodID, false)
    jobject jContext = env->CallStaticObjectMethod(clazz_, staticMethodID);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(jContext, false)
    jmethodID constructID = env->GetMethodID(clazz, "<init>", "(Landroid/content/Context;)V");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(constructID, false)
    jobject extractor = env->NewObject(clazz, constructID, jContext);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(extractor, false)
    mClazz_ = reinterpret_cast<jclass>(env->NewGlobalRef(clazz));
    mInstance_ = env->NewGlobalRef(extractor);
    env->DeleteLocalRef(extractor);
    env->DeleteLocalRef(jContext);
    env->DeleteLocalRef(clazz_);
    env->DeleteLocalRef(clazz);
    return true;
}

bool Media3ExtractorNativeImpl::isOk(JNIEnv* env) {
    NOT_NULL_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(mClazz_, false)
    NOT_NULL_OR_RET_VAL(mInstance_, false)
    return true;
}

jboolean Media3ExtractorNativeImpl::advance(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), false)
    jmethodID methodID = env->GetMethodID(mClazz_, "advance", "()Z");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(methodID, false)
    jboolean result = env->CallBooleanMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    return result;
}

void Media3ExtractorNativeImpl::deleteExtractor(JNIEnv* env) {
    NOT_FALSE_OR_RET(isOk(env))
    jmethodID methodID = env->GetMethodID(mClazz_, "release", "()V");
    NO_EXCEPTION_OR_RET(env)
    env->CallVoidMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET(env)
    env->DeleteGlobalRef(mInstance_);
    mInstance_ = nullptr;
    env->DeleteGlobalRef(mClazz_);
    mClazz_ = nullptr;
}

jint Media3ExtractorNativeImpl::getSampleFlags(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), -1)
    jmethodID methodID = env->GetMethodID(mClazz_, "getSampleFlags", "()I");
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    NOT_NULL_OR_RET_VAL(methodID, -1)
    jint result = env->CallIntMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    return result;
}

jlong Media3ExtractorNativeImpl::getSampleSize(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), -1L)
    jmethodID methodID = env->GetMethodID(mClazz_, "getSampleSize", "()J");
    NO_EXCEPTION_OR_RET_VAL(env, -1L)
    NOT_NULL_OR_RET_VAL(methodID, -1L)
    jlong result = env->CallLongMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, -1L)
    return result;
}

jlong Media3ExtractorNativeImpl::getSampleTime(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), -1L)
    jmethodID methodID = env->GetMethodID(mClazz_, "getSampleTime", "()J");
    NO_EXCEPTION_OR_RET_VAL(env, -1L)
    NOT_NULL_OR_RET_VAL(methodID, -1L)
    jlong result = env->CallLongMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, -1L)
    return result;
}

jint Media3ExtractorNativeImpl::getSampleTrackIndex(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), -1)
    jmethodID methodID = env->GetMethodID(mClazz_, "getSampleTrackIndex", "()I");
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    NOT_NULL_OR_RET_VAL(methodID, -1)
    jint result = env->CallIntMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    return result;
}

jint Media3ExtractorNativeImpl::getTrackCount(JNIEnv* env) {
    NOT_FALSE_OR_RET_VAL(isOk(env), 0)
    jmethodID methodID = env->GetMethodID(mClazz_, "getTrackCount", "()I");
    NO_EXCEPTION_OR_RET_VAL(env, 0)
    NOT_NULL_OR_RET_VAL(methodID, 0)
    int trackCount = env->CallIntMethod(mInstance_, methodID);
    NO_EXCEPTION_OR_RET_VAL(env, 0)
    return trackCount;
}

AMediaFormat* Media3ExtractorNativeImpl::getTrackFormat(JNIEnv* env, jint index) {
    NOT_FALSE_OR_RET_VAL(isOk(env), nullptr)
    jmethodID methodID =
            env->GetMethodID(mClazz_, "getTrackFormat", "(I)Landroid/media/MediaFormat;");
    NO_EXCEPTION_OR_RET_VAL(env, nullptr)
    NOT_NULL_OR_RET_VAL(methodID, nullptr)

    jclass clazz = env->FindClass("android/mediav2/common/cts/EncoderConfigParams");
    NO_EXCEPTION_OR_RET_VAL(env, nullptr)
    NOT_NULL_OR_RET_VAL(clazz, nullptr)
    jmethodID methodID2 = env->GetStaticMethodID(clazz, "serializeMediaFormat",
                                                 "(Landroid/media/MediaFormat;)Ljava/lang/String;");
    NO_EXCEPTION_OR_RET_VAL(env, nullptr)
    NOT_NULL_OR_RET_VAL(methodID2, nullptr)

    jobject jTrackFormat = env->CallObjectMethod(mInstance_, methodID, index);
    NO_EXCEPTION_OR_RET_VAL(env, nullptr)
    NOT_NULL_OR_RET_VAL(jTrackFormat, nullptr)

    jstring jFormatStr =
            static_cast<jstring>(env->CallStaticObjectMethod(clazz, methodID2, jTrackFormat));
    NO_EXCEPTION_OR_RET_VAL(env, nullptr)
    NOT_NULL_OR_RET_VAL(jFormatStr, nullptr)
    const char* cFormatStr = env->GetStringUTFChars(jFormatStr, nullptr);
    AMediaFormat* format =
            deSerializeMediaFormat(cFormatStr, getTokenSeparator(env, clazz).c_str());
    env->ReleaseStringUTFChars(jFormatStr, cFormatStr);
    env->DeleteLocalRef(jFormatStr);
    env->DeleteLocalRef(jTrackFormat);
    env->DeleteLocalRef(clazz);
    return format;
}

jint Media3ExtractorNativeImpl::readSampleData(JNIEnv* env, jobject buffer, jint offset) {
    NOT_FALSE_OR_RET_VAL(isOk(env), -1)
    jmethodID methodID = env->GetMethodID(mClazz_, "readSampleData", "(Ljava/nio/ByteBuffer;I)I");
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    NOT_NULL_OR_RET_VAL(methodID, -1)
    jint read = env->CallIntMethod(mInstance_, methodID, buffer, offset);
    NO_EXCEPTION_OR_RET_VAL(env, -1)
    return read;
}

void Media3ExtractorNativeImpl::seekTo(JNIEnv* env, jlong timeUs, jint mode) {
    NOT_FALSE_OR_RET(isOk(env))
    jmethodID methodID = env->GetMethodID(mClazz_, "seekTo", "(JI)V");
    NO_EXCEPTION_OR_RET(env)
    NOT_NULL_OR_RET(methodID)
    env->CallVoidMethod(mInstance_, methodID, timeUs, mode);
    NO_EXCEPTION_OR_RET(env)
}

jboolean Media3ExtractorNativeImpl::selectTrack(JNIEnv* env, jint index) {
    NOT_FALSE_OR_RET_VAL(isOk(env), false)
    jmethodID methodID = env->GetMethodID(mClazz_, "selectTrack", "(I)V");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(methodID, false)
    env->CallVoidMethod(mInstance_, methodID, index);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    return true;
}

jboolean Media3ExtractorNativeImpl::setDataSource(JNIEnv* env, jstring path) {
    NOT_FALSE_OR_RET_VAL(isOk(env), false)
    jmethodID methodID = env->GetMethodID(mClazz_, "setDataSource", "(Ljava/lang/String;)V");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(methodID, false)
    env->CallVoidMethod(mInstance_, methodID, path);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    return true;
}

jboolean Media3ExtractorNativeImpl::unselectTrack(JNIEnv* env, jint index) {
    NOT_FALSE_OR_RET_VAL(isOk(env), false)
    jmethodID methodID = env->GetMethodID(mClazz_, "unselectTrack", "(I)V");
    NO_EXCEPTION_OR_RET_VAL(env, false)
    NOT_NULL_OR_RET_VAL(methodID, false)
    env->CallVoidMethod(mInstance_, methodID, index);
    NO_EXCEPTION_OR_RET_VAL(env, false)
    return true;
}

MediaExtractorProvider* MediaExtractor_new(JNIEnv* env) {
    MediaExtractorProvider::ExtractorType type;
    if (getExtTypeSel(env) == "media3") {
        type = MediaExtractorProvider::MEDIA3;
    } else if (getExtTypeSel(env) == "framework") {
        type = MediaExtractorProvider::FRAMEWORK;
    } else {
        type = MediaExtractorProvider::UNDEFINED;
    }
    return new MediaExtractorProvider(env, type);
}

media_status_t MediaExtractor_delete(MediaExtractorProvider* extractor) {
    if (extractor != nullptr) delete extractor;
    return AMEDIA_OK;
}

media_status_t MediaExtractor_setDataSourceFd(MediaExtractorProvider* extractor, int fd,
                                              off64_t offset, off64_t length, const char* path) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_setDataSourceFd(extractor->getFrameworkExtractor(), fd, offset,
                                               length);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        jstring jPath = env->NewStringUTF(path);
        bool result = extractor->getMedia3Extractor()->setDataSource(env, jPath);
        env->DeleteLocalRef(jPath);
        return result ? AMEDIA_OK : AMEDIA_ERROR_UNKNOWN;
    }
    return AMEDIA_ERROR_INVALID_OBJECT;
}

size_t MediaExtractor_getTrackCount(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getTrackCount(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getTrackCount(env);
    }
    return 0;
}

AMediaFormat* MediaExtractor_getTrackFormat(MediaExtractorProvider* extractor, size_t idx) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getTrackFormat(extractor->getFrameworkExtractor(), idx);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getTrackFormat(env, idx);
    }
    return nullptr;
}

media_status_t MediaExtractor_selectTrack(MediaExtractorProvider* extractor, size_t idx) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_selectTrack(extractor->getFrameworkExtractor(), idx);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->selectTrack(env, idx) ? AMEDIA_OK
                                                                      : AMEDIA_ERROR_UNKNOWN;
    }
    return AMEDIA_ERROR_INVALID_OBJECT;
}

media_status_t MediaExtractor_unselectTrack(MediaExtractorProvider* extractor, size_t idx) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_unselectTrack(extractor->getFrameworkExtractor(), idx);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->unselectTrack(env, idx) ? AMEDIA_OK
                                                                        : AMEDIA_ERROR_UNKNOWN;
    }
    return AMEDIA_ERROR_INVALID_OBJECT;
}

ssize_t MediaExtractor_readSampleData(MediaExtractorProvider* extractor, uint8_t* buffer,
                                      size_t capacity) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_readSampleData(extractor->getFrameworkExtractor(), buffer, capacity);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        jobject byteBuffer = env->NewDirectByteBuffer(buffer, capacity);
        jint size = extractor->getMedia3Extractor()->readSampleData(env, byteBuffer, 0);
        env->DeleteLocalRef(byteBuffer);
        return size;
    }
    return -1;
}

uint32_t MediaExtractor_getSampleFlags(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getSampleFlags(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getSampleFlags(env);
    }
    return -1;
}

int MediaExtractor_getSampleTrackIndex(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getSampleTrackIndex(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getSampleTrackIndex(env);
    }
    return -1;
}

int64_t MediaExtractor_getSampleTime(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getSampleTime(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getSampleTime(env);
    }
    return -1;
}

bool MediaExtractor_advance(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_advance(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->advance(env);
    }
    return false;
}

media_status_t MediaExtractor_seekTo(MediaExtractorProvider* extractor, int64_t seekPosUs,
                                     SeekMode mode) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_seekTo(extractor->getFrameworkExtractor(), seekPosUs, mode);
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        extractor->getMedia3Extractor()->seekTo(env, seekPosUs, mode);
        return AMEDIA_OK;
    }
    return AMEDIA_ERROR_INVALID_OBJECT;
}

ssize_t MediaExtractor_getSampleSize(MediaExtractorProvider* extractor) {
    if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::FRAMEWORK) {
        return AMediaExtractor_getSampleSize(extractor->getFrameworkExtractor());
    } else if (extractor->getExtractorType() == MediaExtractorProvider::ExtractorType::MEDIA3) {
        JNIEnv* env = extractor->getJNIEnv();
        return extractor->getMedia3Extractor()->getSampleSize(env);
    }
    return -1;
}

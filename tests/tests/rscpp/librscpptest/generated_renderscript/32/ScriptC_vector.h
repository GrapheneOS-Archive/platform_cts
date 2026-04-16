/*
 * Copyright (C) 2011-2014 The Android Open Source Project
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

/*
 * This file is auto-generated. DO NOT MODIFY!
 * The source Renderscript file: cts/tests/tests/rscpp/librscpptest/vector.rscript
 */

#include "RenderScript.h"

using namespace android::RSC;  // NOLINT

/* This class encapsulates access to the exported elements of the script.  Typically, you
 * would instantiate this class once, call the set_* methods for each of the exported global
 * variables you want to change, then call one of the forEach_ methods to invoke a kernel.
 */
class ScriptC_vector : public android::RSC::ScriptC {
private:
public:
    ScriptC_vector(android::RSC::sp<android::RSC::RS> rs);
    virtual ~ScriptC_vector();

    /* Methods to set and get the variables exported by the script. Const variables will not
     * have a setter.
     * 
     * Note that the value returned by the getter may not be the current value of the variable
     * in the script.  The getter will return the initial value of the variable (as defined in
     * the script) or the the last value set by using the setter method.  The script is free to
     * modify its value independently.
     */
    void invoke_vector_test_float(float t);
    void invoke_vector_test_float2(Float2 t);
    void invoke_vector_test_float3(Float3 t);
    void invoke_vector_test_float4(Float4 t);
    void invoke_vector_test_double(double t);
    void invoke_vector_test_double2(Double2 t);
    void invoke_vector_test_double3(Double3 t);
    void invoke_vector_test_double4(Double4 t);
    void invoke_vector_test_char(int8_t t);
    void invoke_vector_test_char2(Byte2 t);
    void invoke_vector_test_char3(Byte3 t);
    void invoke_vector_test_char4(Byte4 t);
    void invoke_vector_test_uchar(uint8_t t);
    void invoke_vector_test_uchar2(UByte2 t);
    void invoke_vector_test_uchar3(UByte3 t);
    void invoke_vector_test_uchar4(UByte4 t);
    void invoke_vector_test_short(int16_t t);
    void invoke_vector_test_short2(Short2 t);
    void invoke_vector_test_short3(Short3 t);
    void invoke_vector_test_short4(Short4 t);
    void invoke_vector_test_ushort(uint16_t t);
    void invoke_vector_test_ushort2(UShort2 t);
    void invoke_vector_test_ushort3(UShort3 t);
    void invoke_vector_test_ushort4(UShort4 t);
    void invoke_vector_test_int(int32_t t);
    void invoke_vector_test_int2(Int2 t);
    void invoke_vector_test_int3(Int3 t);
    void invoke_vector_test_int4(Int4 t);
    void invoke_vector_test_uint(uint32_t t);
    void invoke_vector_test_uint2(UInt2 t);
    void invoke_vector_test_uint3(UInt3 t);
    void invoke_vector_test_uint4(UInt4 t);
    void invoke_vector_test_long(int64_t t);
    void invoke_vector_test_long2(Long2 t);
    void invoke_vector_test_long3(Long3 t);
    void invoke_vector_test_long4(Long4 t);
    void invoke_vector_test_ulong(uint64_t t);
    void invoke_vector_test_ulong2(ULong2 t);
    void invoke_vector_test_ulong3(ULong3 t);
    void invoke_vector_test_ulong4(ULong4 t);
};


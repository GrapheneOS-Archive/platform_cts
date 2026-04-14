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
 * The source Renderscript file: cts/tests/tests/rscpp/librscpptest/fe_all.rscript
 */

#include "RenderScript.h"

using namespace android::RSC;  // NOLINT

/* This class encapsulates access to the exported elements of the script.  Typically, you
 * would instantiate this class once, call the set_* methods for each of the exported global
 * variables you want to change, then call one of the forEach_ methods to invoke a kernel.
 */
class ScriptC_fe_all : public android::RSC::ScriptC {
private:
    /* The following elements are used to verify the types of allocations passed to kernels.
     */
    android::RSC::sp<const android::RSC::Element> __rs_elem_BOOLEAN;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F32;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F32_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F32_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F32_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F64;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F64_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F64_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_F64_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I16;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I16_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I16_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I16_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I32;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I32_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I32_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I32_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I64;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I64_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I64_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I64_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I8;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I8_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I8_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_I8_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U16;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U16_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U16_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U16_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U32;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U32_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U32_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U32_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U64;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U64_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U64_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U64_4;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U8;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U8_2;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U8_3;
    android::RSC::sp<const android::RSC::Element> __rs_elem_U8_4;
public:
    ScriptC_fe_all(android::RSC::sp<android::RSC::RS> rs);
    virtual ~ScriptC_fe_all();

    /* Methods to set and get the variables exported by the script. Const variables will not
     * have a setter.
     * 
     * Note that the value returned by the getter may not be the current value of the variable
     * in the script.  The getter will return the initial value of the variable (as defined in
     * the script) or the the last value set by using the setter method.  The script is free to
     * modify its value independently.
     */
    // No forEach_root(...)
    /* For each kernel of the script corresponds one method.  That method queues the kernel
     * for execution.  The kernel may not have completed nor even started by the time this
     * function returns.  Calls that extract the data out of the output allocation will wait
     * for the kernels to complete.
     */
    void forEach_test_bool(android::RSC::sp<android::RSC::Allocation> ain,
                           android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f64_4(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f64_3(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f64_2(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f64(android::RSC::sp<android::RSC::Allocation> ain,
                          android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f32_4(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f32_3(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f32_2(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_f32(android::RSC::sp<android::RSC::Allocation> ain,
                          android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i64_4(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i64_3(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i64_2(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i64(android::RSC::sp<android::RSC::Allocation> ain,
                          android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i32_4(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i32_3(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i32_2(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i32(android::RSC::sp<android::RSC::Allocation> ain,
                          android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i16_4(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i16_3(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i16_2(android::RSC::sp<android::RSC::Allocation> ain,
                            android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i16(android::RSC::sp<android::RSC::Allocation> ain,
                          android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i8_4(android::RSC::sp<android::RSC::Allocation> ain,
                           android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i8_3(android::RSC::sp<android::RSC::Allocation> ain,
                           android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i8_2(android::RSC::sp<android::RSC::Allocation> ain,
                           android::RSC::sp<android::RSC::Allocation> aout);
    void forEach_test_i8(android::RSC::sp<android::RSC::Allocation> ain,
                         android::RSC::sp<android::RSC::Allocation> aout);
};


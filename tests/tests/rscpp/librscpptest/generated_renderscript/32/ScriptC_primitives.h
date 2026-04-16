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
 * The source Renderscript file: cts/tests/tests/rscpp/librscpptest/primitives.rscript
 */

#include "RenderScript.h"

using namespace android::RSC;  // NOLINT

/* This class encapsulates access to the exported elements of the script.  Typically, you
 * would instantiate this class once, call the set_* methods for each of the exported global
 * variables you want to change, then call one of the forEach_ methods to invoke a kernel.
 */
class ScriptC_primitives : public android::RSC::ScriptC {
private:
    /* For each non-const variable exported by the script, we have an equivalent field.  This
     * field contains the last value this variable was set to using the set_ method.  This may
     * not be current value of the variable in the script, as the script is free to modify its
     * internal variable without changing this field.  If the script initializes the
     * exported variable, the constructor will initialize this field to the same value.
     */
    float mExportVar_floatTest;
    double mExportVar_doubleTest;
    int8_t mExportVar_charTest;
    int16_t mExportVar_shortTest;
    int32_t mExportVar_intTest;
    int64_t mExportVar_longTest;
    int64_t mExportVar_longlongTest;
    bool mExportVar_boolTest;
    android::RSC::sp<const android::RSC::Allocation> mExportVar_allocationTest;
    android::RSC::sp<android::RSC::Allocation> mExportVar_intPtrTest;
    uint8_t mExportVar_ucharTest;
    uint16_t mExportVar_ushortTest;
    uint32_t mExportVar_uintTest;
    uint64_t mExportVar_ulongTest;
    int64_t mExportVar_int64_tTest;
    uint64_t mExportVar_uint64_tTest;
public:
    ScriptC_primitives(android::RSC::sp<android::RSC::RS> rs);
    virtual ~ScriptC_primitives();

    /* Methods to set and get the variables exported by the script. Const variables will not
     * have a setter.
     * 
     * Note that the value returned by the getter may not be the current value of the variable
     * in the script.  The getter will return the initial value of the variable (as defined in
     * the script) or the the last value set by using the setter method.  The script is free to
     * modify its value independently.
     */
    void set_floatTest(float v) {
        setVar(0, &v, sizeof(v));
        mExportVar_floatTest = v;
    }

    float get_floatTest() const {
        return mExportVar_floatTest;
    }

    void set_doubleTest(double v) {
        setVar(1, &v, sizeof(v));
        mExportVar_doubleTest = v;
    }

    double get_doubleTest() const {
        return mExportVar_doubleTest;
    }

    void set_charTest(int8_t v) {
        setVar(2, &v, sizeof(v));
        mExportVar_charTest = v;
    }

    int8_t get_charTest() const {
        return mExportVar_charTest;
    }

    void set_shortTest(int16_t v) {
        setVar(3, &v, sizeof(v));
        mExportVar_shortTest = v;
    }

    int16_t get_shortTest() const {
        return mExportVar_shortTest;
    }

    void set_intTest(int32_t v) {
        setVar(4, &v, sizeof(v));
        mExportVar_intTest = v;
    }

    int32_t get_intTest() const {
        return mExportVar_intTest;
    }

    void set_longTest(int64_t v) {
        setVar(5, &v, sizeof(v));
        mExportVar_longTest = v;
    }

    int64_t get_longTest() const {
        return mExportVar_longTest;
    }

    void set_longlongTest(int64_t v) {
        setVar(6, &v, sizeof(v));
        mExportVar_longlongTest = v;
    }

    int64_t get_longlongTest() const {
        return mExportVar_longlongTest;
    }

    void set_boolTest(bool v) {
        setVar(7, &v, sizeof(v));
        mExportVar_boolTest = v;
    }

    bool get_boolTest() const {
        return mExportVar_boolTest;
    }

    void set_allocationTest(android::RSC::sp<const android::RSC::Allocation> v) {
        setVar(8, v);
        mExportVar_allocationTest = v;
    }

    android::RSC::sp<const android::RSC::Allocation> get_allocationTest() const {
        return mExportVar_allocationTest;
    }

    void bind_intPtrTest(android::RSC::sp<android::RSC::Allocation> v) {
        bindAllocation(v, 9);
        mExportVar_intPtrTest = v;
    }

    android::RSC::sp<android::RSC::Allocation> get_intPtrTest() const {
        return mExportVar_intPtrTest;
    }

    void set_ucharTest(uint8_t v) {
        setVar(10, &v, sizeof(v));
        mExportVar_ucharTest = v;
    }

    uint8_t get_ucharTest() const {
        return mExportVar_ucharTest;
    }

    void set_ushortTest(uint16_t v) {
        setVar(11, &v, sizeof(v));
        mExportVar_ushortTest = v;
    }

    uint16_t get_ushortTest() const {
        return mExportVar_ushortTest;
    }

    void set_uintTest(uint32_t v) {
        setVar(12, &v, sizeof(v));
        mExportVar_uintTest = v;
    }

    uint32_t get_uintTest() const {
        return mExportVar_uintTest;
    }

    void set_ulongTest(uint64_t v) {
        setVar(13, &v, sizeof(v));
        mExportVar_ulongTest = v;
    }

    uint64_t get_ulongTest() const {
        return mExportVar_ulongTest;
    }

    void set_int64_tTest(int64_t v) {
        setVar(14, &v, sizeof(v));
        mExportVar_int64_tTest = v;
    }

    int64_t get_int64_tTest() const {
        return mExportVar_int64_tTest;
    }

    void set_uint64_tTest(uint64_t v) {
        setVar(15, &v, sizeof(v));
        mExportVar_uint64_tTest = v;
    }

    uint64_t get_uint64_tTest() const {
        return mExportVar_uint64_tTest;
    }

    void invoke_test_primitive_types();
};


#!/bin/bash
#
# Copyright (C) 2014 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

# Please change NDK_BUILD to point to the appropriate ndk-build in NDK. It's recommended to
# use the NDK with maximum backward compatibility, such as the NDK bundle in Android SDK.
NDK_BUILD="${NDK_BUILD:-$HOME/Downloads/android-ndk-r29/ndk-build}"

function generateCopyRightComment() {
  local year="$1"
  local isAndroidManifest="$2"
  local lineComment='//'
  local copyrightStart=$'//\n'
  local copyrightEnd=$'\n//'
  local commentStart=""
  local commentEnd=""
  if [[ -n "$isAndroidManifest" ]]; then
    lineComment=""
    copyrightStart=$'<!--\n'
    copyrightEnd=$'\n-->'
    commentStart='<!--'
    commentEnd='-->'
  fi

  copyrightInBp=$(
    cat <<COPYRIGHT_COMMENT
${copyrightStart}${lineComment} Copyright (C) ${year} The Android Open Source Project
${lineComment}
${lineComment} Licensed under the Apache License, Version 2.0 (the "License");
${lineComment} you may not use this file except in compliance with the License.
${lineComment} You may obtain a copy of the License at
${lineComment}
${lineComment}      http://www.apache.org/licenses/LICENSE-2.0
${lineComment}
${lineComment} Unless required by applicable law or agreed to in writing, software
${lineComment} distributed under the License is distributed on an "AS IS" BASIS,
${lineComment} WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
${lineComment} See the License for the specific language governing permissions and
${lineComment} limitations under the License.${copyrightEnd}

${commentStart}${lineComment} Automatically generated file from build_libs.sh.${commentEnd}
${commentStart}${lineComment} DO NOT MODIFY THIS FILE.${commentEnd}
COPYRIGHT_COMMENT
  )
  echo "${copyrightInBp}"
}

function generateAndroidManifest {
  local targetFile="$1"
  local arch="$2"
  local splitNamePart="$3"
  (
    cat <<ANDROIDMANIFEST
<?xml version="1.0" encoding="utf-8"?>
<!-- Automatically generated file from build_libs.sh. -->
<!-- DO NOT MODIFY THIS FILE. -->
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
        package="com.android.cts.splitapp"
        split="lib${splitNamePart}_${arch}">
    <application android:hasCode="false" />
</manifest>
ANDROIDMANIFEST
  ) >"${targetFile}"

}

function generateModuleForContentPartialBp {
  local arch="$1"
  local packagePartialName="$2"
  local rawDir="$3"
  local revisionCodeFlag="$4"

  local extraFlag=""
  if [[ -n "$revisionCodeFlag" ]]; then
    extraFlag=$'\n        "--revision-code '"${revisionCodeFlag}\","
  fi

  localPackage=$(
    cat <<MODULE_CONTENT_FOR_PARTIAL_BP

android_test_helper_app {
    name: "CtsSplitApp${packagePartialName}_${arch}",
    defaults: ["cts_support_defaults"],
    sdk_version: "current",
    java_resource_dirs: ["${rawDir}"],
    // tag this module as a cts test artifact
    test_suites: [
        "general-tests",
    ],
    certificate: ":cts-testkey1",
    aaptflags: [
        "--version-code 100",
        "--replace-version",${extraFlag}
    ],
}
MODULE_CONTENT_FOR_PARTIAL_BP
  )
  echo "${localPackage}"
}

function generateAndroidBp() {
  local targetFile="$1"
  local arch="$2"
  local copyrightInBp=$(generateCopyRightComment "2014")
  local baseSplitBpModule=$(generateModuleForContentPartialBp "${arch}" "" "raw" "")
  local revisionSplitBpModule=$(generateModuleForContentPartialBp "${arch}" "_revision12" "raw_revision" "12")

  (
    cat <<LIBS_ARCH_ANDROID_BP
${copyrightInBp}

package {
    default_team: "trendy_team_framework_android_packages",
    // See: http://go/android-license-faq
    default_applicable_licenses: ["Android-Apache-2.0"],
}
${baseSplitBpModule}
${revisionSplitBpModule}
LIBS_ARCH_ANDROID_BP
  ) >"${targetFile}"
}

# Go build everything
rm -rf tmp obj libs_legacy
if [ -d libs ]; then
  mv libs libs_legacy
fi
mkdir -p libs

cd jni/
$NDK_BUILD clean
$NDK_BUILD
cd ../

for arch in $(ls libs/); do
  (
    mkdir -p tmp/$arch/raw/lib/$arch/
    mv libs/$arch/* tmp/$arch/raw/lib/$arch/

    # The library file name in the new revision apk should have the same file name with base apk.
    mkdir -p tmp/$arch/raw_revision/lib/$arch/
    mv tmp/$arch/raw/lib/$arch/libsplitappjni_revision.so \
      tmp/$arch/raw_revision/lib/$arch/libsplitappjni.so

    archWithoutDash="${arch//[^a-zA-Z0-9_]/_}"
    generateAndroidManifest "tmp/$arch/AndroidManifest.xml" "${archWithoutDash}" ""

    generateAndroidBp "tmp/$arch/Android.bp" "$arch"
  )
done

rm -rf libs obj
mv tmp libs

# Preserve legacy archs (such as armeabi, mips, mips64) from stashed libs
if [ -d libs_legacy ]; then
  for arch in $(ls libs_legacy/); do
    if [ ! -d "libs/$arch" ]; then
      cp -r "libs_legacy/$arch" "libs/"
    fi
  done
  rm -rf libs_legacy
fi

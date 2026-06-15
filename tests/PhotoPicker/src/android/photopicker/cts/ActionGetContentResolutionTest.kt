/*
 * Copyright (C) 2026 The Android Open Source Project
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

package android.photopicker.cts

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.cts.photopicker.lib.PhotoPickerTestRule
import android.photopicker.cts.util.PhotoPickerPackageUtils
import android.provider.CloudMediaProviderContract
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ActionGetContentResolutionTest {

    private val TAG = "ActionGetContentResolutionTest"

    /**
     * Helper to assert GET_CONTENT resolution.
     *
     * NOTE: We only test which package the PackageManager resolves the intent to.
     * We do not test internal redirections made by DocumentsUI (or PhotoPicker) after launch.
     *
     * @param mimeType The MIME type for the intent.
     * @param acceptPhotoPickerFallback True if PhotoPicker is an acceptable fallback for this
     *   MIME type for backward compatibility with older versions where DocumentsUI redirection is
     *   missing. False if it must resolve to DocumentsUI.
     */
    private fun assertGetContentResolution(mimeType: String?, acceptPhotoPickerFallback: Boolean) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val packageManager = context.packageManager

        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            if (mimeType != null) {
                type = mimeType
            }
        }

        // MATCH_DEFAULT_ONLY is required to match what startActivity() does for implicit intents,
        // which only resolves activities that have CATEGORY_DEFAULT.
        val resolvedInfo = packageManager.resolveActivity(
            intent, PackageManager.MATCH_DEFAULT_ONLY) ?: throw IllegalStateException(
            "Could not resolve to a valid activity for ACTION_GET_CONTENT with type $mimeType."
        )

        val resolvedPackageName = resolvedInfo.activityInfo.packageName
        val expectedDocsUiPackageName = PhotoPickerPackageUtils.getDocumentsUiPackageName()

        if (resolvedPackageName == expectedDocsUiPackageName) {
            // Case 1: Verify that we resolved to DocumentsUI

            // 1. Assert package name matches regex (extra safety check to ensure it is DocumentsUI)
            assertWithMessage("Expected resolved package name to match DocumentsUI pattern")
                .that(
                    PhotoPickerPackageUtils.DOCUMENTSUI_PACKAGE_PATTERN.matcher(
                        resolvedPackageName
                    ).matches()
                ).isTrue()

            // 2. Assert package holds MANAGE_DOCUMENTS permission (signature/role permission)
            assertWithMessage(
                "Expected package $resolvedPackageName to hold MANAGE_DOCUMENTS permission"
            )
                .that(
                    packageManager.checkPermission(
                        Manifest.permission.MANAGE_DOCUMENTS,
                        resolvedPackageName
                    )
                ).isEqualTo(PackageManager.PERMISSION_GRANTED)
        } else if (acceptPhotoPickerFallback) {
            // Case 2: Resolved to PhotoPicker. We verify it matches the PhotoPicker package
            // as an acceptable fallback for backward compatibility.

            Log.i(
                TAG,
                "Resolved to PhotoPicker fallback for backward compatibility, mimeType: $mimeType"
            )

            // 1. Verify resolved package is the same package that handles ACTION_PICK_IMAGES
            val expectedPhotoPickerPackageName = PhotoPickerPackageUtils.getPhotoPickerPackageName()
            assertWithMessage("Expected package to match that handling ACTION_PICK_IMAGES")
                .that(resolvedPackageName).isEqualTo(expectedPhotoPickerPackageName)

            // 2. Verify package name matches regex (extra safety check to ensure it is PhotoPicker)
            assertWithMessage("Expected package to match modern/legacy PhotoPicker patterns")
                .that(
                    PhotoPickerTestRule.MODERN_PHOTOPICKER_PACKAGE_PATTERN.matcher(
                        resolvedPackageName
                    ).matches() ||
                    PhotoPickerTestRule.LEGACY_PHOTOPICKER_PACKAGE_PATTERN.matcher(
                        resolvedPackageName
                    ).matches()
                ).isTrue()

            // 3. Verify package holds MANAGE_CLOUD_MEDIA_PROVIDERS permission
            assertWithMessage("Expected package to hold MANAGE_CLOUD_MEDIA_PROVIDERS")
                .that(
                    packageManager.checkPermission(
                        CloudMediaProviderContract.MANAGE_CLOUD_MEDIA_PROVIDERS_PERMISSION,
                        resolvedPackageName
                    )
                ).isEqualTo(PackageManager.PERMISSION_GRANTED)
        } else {
            fail("Intent for $mimeType resolved to unexpected package: $resolvedPackageName")
        }
    }

    @Test
    fun testActionGetContentResolvesToDocumentsUi_image() {
        // PhotoPicker fallback is acceptable for image/* on older versions
        assertGetContentResolution("image/*", acceptPhotoPickerFallback = true)
    }

    @Test
    fun testActionGetContentResolvesToDocumentsUi_video() {
        // PhotoPicker fallback is acceptable for video/* on older versions
        assertGetContentResolution("video/*", acceptPhotoPickerFallback = true)
    }

    @Test
    fun testActionGetContentResolvesToDocumentsUi_audio() {
        // PhotoPicker doesn't handle audio, so it must resolve to DocumentsUI (no fallback)
        assertGetContentResolution("audio/*", acceptPhotoPickerFallback = false)
    }

    @Test
    fun testActionGetContentResolvesToDocumentsUi_wildcard() {
        // PhotoPicker fallback is acceptable for wildcard */* on older versions/configurations
        // where GET_CONTENT takeover alias is active.
        assertGetContentResolution("*/*", acceptPhotoPickerFallback = true)
    }

    @Test
    fun testActionGetContentResolvesToDocumentsUi_pdf() {
        // PhotoPicker doesn't handle pdf, so it must resolve to DocumentsUI (no fallback)
        assertGetContentResolution("application/pdf", acceptPhotoPickerFallback = false)
    }
}

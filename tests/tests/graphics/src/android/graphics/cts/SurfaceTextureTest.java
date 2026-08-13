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

package android.graphics.cts;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.graphics.PixelFormat;
import android.graphics.SurfaceTexture;
import android.hardware.SyncFence;
import android.media.Image;
import android.media.ImageWriter;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.view.Surface;

import androidx.test.filters.SmallTest;
import androidx.test.runner.AndroidJUnit4;

import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class SurfaceTextureTest {
    private EGLDisplay mEglDisplay = EGL14.EGL_NO_DISPLAY;
    private EGLConfig mEglConfig = null;
    private EGLSurface mEglPbuffer = EGL14.EGL_NO_SURFACE;
    private EGLContext mEglContext = EGL14.EGL_NO_CONTEXT;

    private void setupEgl() throws Throwable {
        mEglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        if (mEglDisplay == EGL14.EGL_NO_DISPLAY) {
            throw new RuntimeException("no EGL display");
        }
        int[] major = new int[1];
        int[] minor = new int[1];
        if (!EGL14.eglInitialize(mEglDisplay, major, 0, minor, 0)) {
            throw new RuntimeException("error in eglInitialize");
        }

        int[] numConfigs = new int[1];
        EGLConfig[] configs = new EGLConfig[1];
        if (!EGL14.eglChooseConfig(
                mEglDisplay,
                new int[] {
                    EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_NONE
                },
                0,
                configs,
                0,
                1,
                numConfigs,
                0)) {
            throw new RuntimeException("eglChooseConfig failed");
        }
        mEglConfig = configs[0];

        mEglPbuffer =
                EGL14.eglCreatePbufferSurface(
                        mEglDisplay,
                        mEglConfig,
                        new int[] {EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE},
                        0);
        if (mEglPbuffer == EGL14.EGL_NO_SURFACE) {
            throw new RuntimeException("eglCreatePbufferSurface failed");
        }

        mEglContext =
                EGL14.eglCreateContext(
                        mEglDisplay,
                        mEglConfig,
                        EGL14.EGL_NO_CONTEXT,
                        new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE},
                        0);
        if (mEglContext == EGL14.EGL_NO_CONTEXT) {
            throw new RuntimeException("eglCreateContext failed");
        }

        if (!EGL14.eglMakeCurrent(mEglDisplay, mEglPbuffer, mEglPbuffer, mEglContext)) {
            throw new RuntimeException("eglMakeCurrent failed");
        }
    }

    private void destroyEgl() {
        if (mEglDisplay != EGL14.EGL_NO_DISPLAY) {
            EGL14.eglMakeCurrent(
                    mEglDisplay, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            if (mEglContext != EGL14.EGL_NO_CONTEXT) {
                EGL14.eglDestroyContext(mEglDisplay, mEglContext);
            }
            if (mEglPbuffer != EGL14.EGL_NO_SURFACE) {
                EGL14.eglDestroySurface(mEglDisplay, mEglPbuffer);
            }
            EGL14.eglTerminate(mEglDisplay);
        }
    }

    private boolean isNativeFenceSupported() {
        String eglExtensions = EGL14.eglQueryString(mEglDisplay, EGL14.EGL_EXTENSIONS);
        return eglExtensions.contains("EGL_ANDROID_native_fence_sync");
    }

    @Test
    public void testReleaseFenceSignaled() throws Throwable {
        try {
            setupEgl();
            assumeTrue(isNativeFenceSupported());

            int[] texIds = new int[1];
            GLES20.glGenTextures(1, texIds, 0);
            int textureId = texIds[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId);

            SurfaceTexture surfaceTexture = new SurfaceTexture(textureId);
            surfaceTexture.setDefaultBufferSize(640, 480);
            Surface surface = new Surface(surfaceTexture);

            ImageWriter writer =
                    new ImageWriter.Builder(surface)
                            .setMaxImages(2)
                            .setImageFormat(PixelFormat.RGBA_8888)
                            .build();

            // Queue 1st frame
            Image image1 = writer.dequeueInputImage();
            writer.queueInputImage(image1);

            // Acquire 1st frame
            surfaceTexture.updateTexImage();

            // Queue 2nd frame
            Image image2 = writer.dequeueInputImage();
            writer.queueInputImage(image2);

            // Acquire 2nd frame (this should release 1st frame)
            surfaceTexture.updateTexImage();

            // Dequeue 3rd frame (which should be the recycled 1st frame)
            Image image3 = writer.dequeueInputImage();

            // Get the release fence from the dequeued image
            SyncFence releaseFence = image3.getFence();
            assertNotNull(releaseFence);
            assertTrue(releaseFence.isValid());

            // Clean up
            image3.close();
            writer.close();
            surface.release();
            surfaceTexture.release();
            GLES20.glDeleteTextures(1, texIds, 0);
        } finally {
            destroyEgl();
        }
    }
}

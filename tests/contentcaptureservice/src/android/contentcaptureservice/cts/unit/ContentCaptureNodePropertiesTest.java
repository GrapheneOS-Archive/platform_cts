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
package android.contentcaptureservice.cts.unit;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;

import android.graphics.Rect;
import android.platform.test.annotations.AppModeFull;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.autofill.AutofillId;
import android.view.contentcapture.ContentCaptureNodeProperties;
import android.view.contentcapture.flags.Flags;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

@AppModeFull(reason = "unit test")
@RunWith(JUnit4.class)
@RequiresFlagsEnabled(Flags.FLAG_CCAPI_NEXT_ENABLED)
public class ContentCaptureNodePropertiesTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testDefaultValues() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        assertThat(properties.hasParentId()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getParentId());
        assertThat(properties.hasBounds()).isFalse();
        Rect outBounds = new Rect();
        assertThrows(IllegalStateException.class, () -> properties.getBounds(outBounds));
        assertThat(properties.hasText()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getText());
        assertThat(properties.hasContentDescription()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getContentDescription());
    }

    @Test
    public void testSetAndGetParentId() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        AutofillId parentId = new AutofillId(1);
        properties.setParentId(parentId);
        assertThat(properties.hasParentId()).isTrue();
        assertThat(properties.getParentId()).isEqualTo(parentId);

        properties.setParentId(null);
        assertThat(properties.hasParentId()).isTrue();
        assertThat(properties.getParentId()).isNull();
    }

    @Test
    public void testGetParentId_whenHasParentIdIsFalse_throws() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        assertThat(properties.hasParentId()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getParentId());
    }

    @Test
    public void testSetAndGetBounds() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        properties.setBounds(10, 20, 30, 40);
        assertThat(properties.hasBounds()).isTrue();
        Rect outBounds = new Rect();
        properties.getBounds(outBounds);
        assertThat(outBounds).isEqualTo(new Rect(10, 20, 30, 40));
    }

    @Test
    public void testGetBounds_whenHasBoundsIsFalse_throws() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        assertThat(properties.hasBounds()).isFalse();
        Rect outBounds = new Rect(5, 10, 15, 20);
        assertThrows(IllegalStateException.class, () -> properties.getBounds(outBounds));
    }

    @Test
    public void testSetAndGetText() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        properties.setText("test text");
        assertThat(properties.hasText()).isTrue();
        assertThat(properties.getText().toString()).isEqualTo("test text");

        properties.setText(null);
        assertThat(properties.hasText()).isTrue();
        assertThat(properties.getText()).isNull();
    }

    @Test
    public void testGetText_whenHasTextIsFalse_throws() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        assertThat(properties.hasText()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getText());
    }

    @Test
    public void testSetAndGetContentDescription() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        properties.setContentDescription("test desc");
        assertThat(properties.hasContentDescription()).isTrue();
        assertThat(properties.getContentDescription().toString()).isEqualTo("test desc");

        properties.setContentDescription(null);
        assertThat(properties.hasContentDescription()).isTrue();
        assertThat(properties.getContentDescription()).isNull();
    }

    @Test
    public void testGetContentDescription_whenHasContentDescriptionIsFalse_throws() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        assertThat(properties.hasContentDescription()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getContentDescription());
    }

    @Test
    public void testClear() {
        ContentCaptureNodeProperties properties = new ContentCaptureNodeProperties();
        properties.setParentId(new AutofillId(1));
        properties.setBounds(10, 20, 30, 40);
        properties.setText("test");
        properties.setContentDescription("desc");

        properties.clear();

        assertThat(properties.hasParentId()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getParentId());
        assertThat(properties.hasBounds()).isFalse();
        Rect outBounds = new Rect();
        assertThrows(IllegalStateException.class, () -> properties.getBounds(outBounds));
        assertThat(properties.hasText()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getText());
        assertThat(properties.hasContentDescription()).isFalse();
        assertThrows(IllegalStateException.class, () -> properties.getContentDescription());
    }
}

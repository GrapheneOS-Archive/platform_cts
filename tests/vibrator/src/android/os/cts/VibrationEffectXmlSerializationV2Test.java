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

package android.os.cts;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.os.VibrationEffect;
import android.os.vibrator.Flags;
import android.os.vibrator.cts.R;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.VibrationEffectInflater;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

@SmallTest
@RunWith(AndroidJUnit4.class)
@ApiTest(apis = {
        "android.os.VibrationEffect#parseFromXml",
        "android.view.VibrationEffectInflater#from",
        "android.view.VibrationEffectInflater#inflate"
})
@RequiresFlagsEnabled({
        Flags.FLAG_VIBRATION_XML_APIS_V2,
        Flags.FLAG_COMPOSITION_API,
        Flags.FLAG_BEATING_EFFECT_API,
        Flags.FLAG_NORMALIZED_PWLE_EFFECTS
})
public class VibrationEffectXmlSerializationV2Test {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testParseFromXml_presets_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"0\">"
                + "<preset presetEnum=\"click\" scale=\"0.8\" />"
                + "</event>"
                + "<event startTimeMillis=\"10\">"
                + "<preset presetEnum=\"tick\" scale=\"0.5\" />"
                + "</event>"
                + "<event startTimeMillis=\"20\">"
                + "<preset presetEnum=\"low_tick\" scale=\"1.0\" />"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .addPreset(10, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_TICK, 0.5f))
                .addPreset(20, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_LOW_TICK, 1.0f))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testParseFromXml_beatingEnvelope_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"20\">"
                + "<beatingEnvelope sharpness=\"0.7\" beatsPerSecond=\"10.0\">"
                + "<controlPoint amplitudeScale=\"1.0\" durationMillis=\"100\" />"
                + "<controlPoint amplitudeScale=\"0.5\" durationMillis=\"150\" />"
                + "<controlPoint amplitudeScale=\"0.0\" durationMillis=\"200\" />"
                + "</beatingEnvelope>"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(20, new VibrationEffect.Envelope.BeatingEnvelopeBuilder(0.7f, 10.0f)
                        .addControlPoint(1.0f, 100)
                        .addControlPoint(0.5f, 150)
                        .addControlPoint(0.0f, 200)
                        .build())
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testParseFromXml_basicEnvelope_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"0\">"
                + "<basicEnvelope initialSharpness=\"0.5\">"
                + "<controlPoint intensity=\"0.8\" sharpness=\"0.6\" durationMillis=\"120\" />"
                + "<controlPoint intensity=\"0.4\" sharpness=\"0.5\" durationMillis=\"100\" />"
                + "<controlPoint intensity=\"0.0\" sharpness=\"0.4\" durationMillis=\"30\" />"
                + "</basicEnvelope>"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(0, VibrationEffect.Envelope.create(
                        new VibrationEffect.BasicEnvelopeBuilder()
                                .setInitialSharpness(0.5f)
                                .addControlPoint(0.8f, 0.6f, 120)
                                .addControlPoint(0.4f, 0.5f, 100)
                                .addControlPoint(0.0f, 0.4f, 30)
                ))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testParseFromXml_advancedEnvelope_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"10\">"
                + "<advancedEnvelope initialFrequency=\"150.0\">"
                + "<controlPoint amplitude=\"0.8\" frequencyHz=\"150.0\" durationMillis=\"100\" />"
                + "<controlPoint amplitude=\"0.5\" frequencyHz=\"120.0\" durationMillis=\"150\" />"
                + "<controlPoint amplitude=\"0.2\" frequencyHz=\"100.0\" durationMillis=\"200\" />"
                + "</advancedEnvelope>"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(10, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .setInitialFrequencyHz(150f)
                                .addControlPoint(0.8f, 150f, 100)
                                .addControlPoint(0.5f, 120f, 150)
                                .addControlPoint(0.2f, 100f, 200)
                ))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testParseFromXml_mixedEvents_isSuccessful() throws Exception {
        String xml = "<hapticPattern version=\"2.0\">"
                + "<hapticEffect>"
                + "<event startTimeMillis=\"0\">"
                + "<preset presetEnum=\"click\" scale=\"0.8\" />"
                + "</event>"
                + "<event startTimeMillis=\"50\">"
                + "<basicEnvelope initialSharpness=\"0.5\">"
                + "<controlPoint intensity=\"0.8\" sharpness=\"0.6\" durationMillis=\"120\" />"
                + "<controlPoint intensity=\"0.0\" sharpness=\"0.6\" durationMillis=\"30\" />"
                + "</basicEnvelope>"
                + "</event>"
                + "<event startTimeMillis=\"200\">"
                + "<advancedEnvelope initialFrequency=\"150.0\">"
                + "<controlPoint amplitude=\"0.8\" frequencyHz=\"150.0\" durationMillis=\"100\" />"
                + "<controlPoint amplitude=\"0.2\" frequencyHz=\"100.0\" durationMillis=\"200\" />"
                + "</advancedEnvelope>"
                + "</event>"
                + "<event startTimeMillis=\"500\">"
                + "<beatingEnvelope sharpness=\"0.7\" beatsPerSecond=\"10.0\">"
                + "<controlPoint amplitudeScale=\"1.0\" durationMillis=\"100\" />"
                + "<controlPoint amplitudeScale=\"0.0\" durationMillis=\"200\" />"
                + "</beatingEnvelope>"
                + "</event>"
                + "<event startTimeMillis=\"800\">"
                + "<preset presetEnum=\"tick\" scale=\"0.5\" />"
                + "</event>"
                + "</hapticEffect>"
                + "</hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        VibrationEffect effect = VibrationEffect.parseFromXml(inputStream);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .addEnvelope(50, VibrationEffect.Envelope.create(
                        new VibrationEffect.BasicEnvelopeBuilder()
                                .setInitialSharpness(0.5f)
                                .addControlPoint(0.8f, 0.6f, 120)
                                .addControlPoint(0.0f, 0.6f, 30)
                ))
                .addEnvelope(200, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .setInitialFrequencyHz(150f)
                                .addControlPoint(0.8f, 150f, 100)
                                .addControlPoint(0.2f, 100f, 200)
                ))
                .addEnvelope(500, new VibrationEffect.Envelope.BeatingEnvelopeBuilder(0.7f, 10.0f)
                        .addControlPoint(1.0f, 100)
                        .addControlPoint(0.0f, 200)
                        .build())
                .addPreset(800, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_TICK, 0.5f))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testParseFromXml_nullStream_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> VibrationEffect.parseFromXml(null));
    }

    @Test
    public void testParseFromXml_invalidXml_throwsVibrationParseException() {
        String xml = "<hapticPattern version=\"2.0\"><invalidTag/></hapticPattern>";
        ByteArrayInputStream inputStream = new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8));
        assertThrows(VibrationEffect.VibrationParseException.class, () -> VibrationEffect.parseFromXml(inputStream));
    }

    @Test
    public void testInflate_mixedEvents_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.mixed_events);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .addPreset(10, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_TICK, 0.5f))
                .addPreset(20, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_LOW_TICK, 1.0f))
                .addEnvelope(50, VibrationEffect.Envelope.create(
                        new VibrationEffect.BasicEnvelopeBuilder()
                                .setInitialSharpness(0.5f)
                                .addControlPoint(0.8f, 0.6f, 120)
                                .addControlPoint(0.4f, 0.5f, 100)
                                .addControlPoint(0.0f, 0.6f, 30)))
                .addEnvelope(300, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .setInitialFrequencyHz(150.0f)
                                .addControlPoint(0.5f, 200.0f, 150)
                                .addControlPoint(0.8f, 150.0f, 100)
                                .addControlPoint(0.2f, 100.0f, 200)))
                .addEnvelope(750, new VibrationEffect.Envelope.BeatingEnvelopeBuilder(0.7f, 10.0f)
                        .addControlPoint(1.0f, 100)
                        .addControlPoint(0.5f, 150)
                        .addControlPoint(0.0f, 200)
                        .build())
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testInflate_presets_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.presets);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addPreset(0, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK, 0.8f))
                .addPreset(10, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_TICK, 0.5f))
                .addPreset(20, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_LOW_TICK, 1.0f))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testInflate_basicEnvelope_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.basic_envelope);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(0, VibrationEffect.Envelope.create(
                        new VibrationEffect.BasicEnvelopeBuilder()
                                .setInitialSharpness(0.5f)
                                .addControlPoint(0.8f, 0.6f, 120)
                                .addControlPoint(0.4f, 0.5f, 100)
                                .addControlPoint(0.0f, 0.4f, 30)
                ))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testInflate_advancedEnvelope_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.advanced_envelope);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(10, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .setInitialFrequencyHz(150f)
                                .addControlPoint(0.8f, 150f, 100)
                                .addControlPoint(0.5f, 120f, 150)
                                .addControlPoint(0.2f, 100f, 200)
                ))
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testInflate_beatingEnvelope_isSuccessful() throws Exception {
        Context context = androidx.test.core.app.ApplicationProvider.getApplicationContext();
        VibrationEffect effect = VibrationEffectInflater.from(context).inflate(
                R.xml.beating_envelope);

        VibrationEffect expectedEffect = new VibrationEffect.Builder()
                .addEnvelope(20, new VibrationEffect.Envelope.BeatingEnvelopeBuilder(0.7f, 10.0f)
                        .addControlPoint(1.0f, 100)
                        .addControlPoint(0.5f, 150)
                        .addControlPoint(0.0f, 200)
                        .build())
                .build();

        assertThat(effect).isEqualTo(expectedEffect);
    }

    @Test
    public void testFrom_nullContext_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> VibrationEffectInflater.from(null));
    }
}

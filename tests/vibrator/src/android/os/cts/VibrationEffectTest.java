/*
 * Copyright (C) 2017 The Android Open Source Project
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

import static android.os.vibrator.Flags.FLAG_COMPOSITION_API;
import static android.os.vibrator.Flags.FLAG_BEATING_EFFECT_API;
import static android.os.vibrator.Flags.FLAG_NORMALIZED_PWLE_EFFECTS;

import static com.google.common.truth.Truth.assertThat;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.fail;

import android.os.Parcel;
import android.os.PersistableBundle;
import android.os.VibrationEffect;
import android.os.vibrator.BasicPwleSegment;
import android.os.vibrator.BeatingSegment;
import android.os.vibrator.Flags;
import android.os.vibrator.PrebakedSegment;
import android.os.vibrator.PresetSegment;
import android.os.vibrator.PrimitiveSegment;
import android.os.vibrator.PwleSegment;
import android.os.vibrator.StepSegment;
import android.os.vibrator.VibrationEffectSegment;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;

import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.AndroidJUnit4;

import com.android.compatibility.common.util.AdoptShellPermissionsRule;
import com.android.compatibility.common.util.ApiTest;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.List;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class VibrationEffectTest {
    private static final long TEST_TIMING = 100;
    private static final int TEST_AMPLITUDE = 100;
    private static final float TEST_FLOAT_AMPLITUDE = TEST_AMPLITUDE / 255f;
    private static final float TEST_TOLERANCE = 1e-5f;

    private static final long[] TEST_TIMINGS = new long[]{100, 100, 200};
    private static final int[] TEST_AMPLITUDES =
            new int[]{255, 0, 102};
    private static final float[] TEST_FLOAT_AMPLITUDES =
            new float[]{1f, 0f, 0.4f};

    private static final VibrationEffect TEST_ONE_SHOT =
            VibrationEffect.createOneShot(TEST_TIMING, TEST_AMPLITUDE);
    private static final VibrationEffect TEST_WAVEFORM =
            VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, -1);
    private static final VibrationEffect TEST_WAVEFORM_NO_AMPLITUDES =
            VibrationEffect.createWaveform(TEST_TIMINGS, -1);

    private static final VibrationEffect TEST_PREBAKED =
            VibrationEffect.get(VibrationEffect.EFFECT_CLICK, true);
    private static final VibrationEffect TEST_COMPOSED =
            VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SLOW_RISE, 0.8f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f, /* delay= */ 10)
                    .compose();
    private static final VibrationEffect TEST_VENDOR =
            VibrationEffect.createVendorEffect(createTestVendorData());

    @Rule(order = 0)
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Rule(order = 1)
    public final AdoptShellPermissionsRule mAdoptShellPermissionsRule =
            new AdoptShellPermissionsRule(
                    InstrumentationRegistry.getInstrumentation().getUiAutomation(),
                    new String[] {android.Manifest.permission.VIBRATE_VENDOR_EFFECTS});

    @Test
    public void testCreateOneShot() {
        VibrationEffect e = VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE);
        assertThat(e.getDuration()).isEqualTo(100);
        assertAmplitude(VibrationEffect.DEFAULT_AMPLITUDE, e, 0);

        e = VibrationEffect.createOneShot(1, 1);
        assertThat(e.getDuration()).isEqualTo(1);
        assertAmplitude(1 / 255f, e, 0);

        e = VibrationEffect.createOneShot(1000, 255);
        assertThat(e.getDuration()).isEqualTo(1000);
        assertAmplitude(1f, e, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    public void testCreateOneShotFailsBadTiming() {
        VibrationEffect.createOneShot(0, TEST_AMPLITUDE);
    }

    @Test
    public void testCreateOneShotFailsBadAmplitude() {
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createOneShot(TEST_TIMING, -2));

        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createOneShot(TEST_TIMING, 0));

        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createOneShot(TEST_TIMING, 256));
    }

    @Test
    public void testOneShotEquals() {
        VibrationEffect otherEffect = VibrationEffect.createOneShot(TEST_TIMING, TEST_AMPLITUDE);
        assertThat(otherEffect).isEqualTo(TEST_ONE_SHOT);
        assertThat(otherEffect.hashCode()).isEqualTo(TEST_ONE_SHOT.hashCode());
    }

    @Test
    public void testOneShotNotEqualsAmplitude() {
        VibrationEffect otherEffect =
                VibrationEffect.createOneShot(TEST_TIMING, TEST_AMPLITUDE - 1);
        assertThat(otherEffect).isNotEqualTo(TEST_ONE_SHOT);
    }

    @Test
    public void testOneShotNotEqualsTiming() {
        VibrationEffect otherEffect =
                VibrationEffect.createOneShot(TEST_TIMING - 1, TEST_AMPLITUDE);
        assertThat(otherEffect).isNotEqualTo(TEST_ONE_SHOT);
    }

    @Test
    public void testOneShotEqualsWithDefaultAmplitude() {
        VibrationEffect effect =
                VibrationEffect.createOneShot(TEST_TIMING, VibrationEffect.DEFAULT_AMPLITUDE);
        VibrationEffect otherEffect =
                VibrationEffect.createOneShot(TEST_TIMING, VibrationEffect.DEFAULT_AMPLITUDE);
        assertThat(otherEffect).isEqualTo(effect);
        assertThat(otherEffect.hashCode()).isEqualTo(effect.hashCode());
    }

    @Test
    public void testCreatePrebaked() {
        int[] ids = { VibrationEffect.EFFECT_CLICK, VibrationEffect.EFFECT_DOUBLE_CLICK,
                VibrationEffect.EFFECT_TICK, VibrationEffect.EFFECT_THUD,
                VibrationEffect.EFFECT_POP, VibrationEffect.EFFECT_HEAVY_CLICK,
                VibrationEffect.EFFECT_TEXTURE_TICK };
        boolean[] fallbacks = { false, true };
        for (int id : ids) {
            for (boolean fallback : fallbacks) {
                VibrationEffect effect = VibrationEffect.get(id, fallback);
                assertThat(effect.getDuration()).isEqualTo(-1);
                assertPrebakedEffectId(id, effect, 0);
                assertShouldFallback(fallback, effect, 0);
            }
        }
    }

    @Test
    public void testPrebakedEquals() {
        VibrationEffect otherEffect = VibrationEffect.get(VibrationEffect.EFFECT_CLICK, true);
        assertThat(otherEffect).isEqualTo(TEST_PREBAKED);
        assertThat(otherEffect.hashCode()).isEqualTo(TEST_PREBAKED.hashCode());
    }

    @Test
    public void testCreatePredefined() {
        VibrationEffect expectedEffect = VibrationEffect.get(
                VibrationEffect.EFFECT_DOUBLE_CLICK, true);
        VibrationEffect predefinedEffect = VibrationEffect.createPredefined(
                VibrationEffect.EFFECT_DOUBLE_CLICK);
        assertThat(predefinedEffect).isEqualTo(expectedEffect);
        assertThat(predefinedEffect.hashCode()).isEqualTo(expectedEffect.hashCode());
    }

    @Test
    public void testCreateWaveform() {
        VibrationEffect effect = VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, -1);
        assertArrayEquals(TEST_TIMINGS, getTimings(effect));
        assertThat(getRepeatIndex(effect)).isEqualTo(-1);
        assertThat(effect.getDuration()).isEqualTo(400);
        for (int i = 0; i < TEST_TIMINGS.length; i++) {
            assertAmplitude(TEST_FLOAT_AMPLITUDES[i], effect, i);
        }

        effect = VibrationEffect.createWaveform(new long[] { 10 },
                new int[] { VibrationEffect.DEFAULT_AMPLITUDE }, -1);
        assertAmplitude(VibrationEffect.DEFAULT_AMPLITUDE, effect, /* index= */ 0);

        effect = VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, 0);
        assertThat(getRepeatIndex(effect)).isEqualTo(0);

        effect = VibrationEffect.createWaveform(
                TEST_TIMINGS, TEST_AMPLITUDES, TEST_AMPLITUDES.length - 1);
        assertThat(getRepeatIndex(effect)).isEqualTo(TEST_AMPLITUDES.length - 1);
    }

    @Test
    public void testCreateWaveformFailsDifferentArraySize() {
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(
                        Arrays.copyOfRange(TEST_TIMINGS, 0, TEST_TIMINGS.length - 1),
                        TEST_AMPLITUDES, -1));

        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS,
                        Arrays.copyOfRange(TEST_AMPLITUDES, 0, TEST_AMPLITUDES.length - 1), -1));
    }

    @Test
    public void testCreateWaveformFailsRepeatIndexOutOfBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, -2));

        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES,
                        TEST_AMPLITUDES.length));
    }

    @Test
    public void testCreateWaveformFailsBadTimingValues() {
        final long[] badTimings = Arrays.copyOf(TEST_TIMINGS, TEST_TIMINGS.length);
        badTimings[1] = -1;
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(badTimings,TEST_AMPLITUDES, -1));

        final long[] emptyTimings = new long[TEST_TIMINGS.length];
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(emptyTimings, TEST_AMPLITUDES, -1));
    }

    @Test
    public void testCreateWaveformFailsBadAmplitudeValues() {
        final int[] negativeAmplitudes = new int[TEST_TIMINGS.length];
        negativeAmplitudes[1] = -2;
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, negativeAmplitudes, -1));

        final int[] highAmplitudes = new int[TEST_TIMINGS.length];
        highAmplitudes[1] = 256;
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, highAmplitudes, -1));
    }

    @Test
    public void testCreateWaveformWithNoAmplitudes() {
        VibrationEffect effect = VibrationEffect.createWaveform(TEST_TIMINGS, -1);
        assertArrayEquals(TEST_TIMINGS, getTimings(effect));
        assertThat(getRepeatIndex(effect)).isEqualTo(-1);
        for (int i = 0; i < TEST_TIMINGS.length; i++) {
            assertAmplitude(i % 2 == 0 ? 0 : VibrationEffect.DEFAULT_AMPLITUDE, effect, i);
        }

        effect = VibrationEffect.createWaveform(TEST_TIMINGS, 0);
        assertThat(getRepeatIndex(effect)).isEqualTo(0);

        effect = VibrationEffect.createWaveform(TEST_TIMINGS, TEST_TIMINGS.length - 1);
        assertThat(getRepeatIndex(effect)).isEqualTo(TEST_TIMINGS.length - 1);
    }

    @Test
    public void testCreateWaveformWithNoAmplitudesFailsRepeatIndexOutOfBounds() {
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, -2));

        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.createWaveform(TEST_TIMINGS, TEST_TIMINGS.length));
    }

    @Test
    public void testWaveformEquals() {
        VibrationEffect effect = VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, -1);
        VibrationEffect otherEffect =
                VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, -1);
        assertThat(otherEffect).isEqualTo(effect);
        assertThat(otherEffect.hashCode()).isEqualTo(effect.hashCode());
    }

    @Test
    public void testWaveformNotEqualsDifferentRepeatIndex() {
        VibrationEffect otherEffect =
                VibrationEffect.createWaveform(TEST_TIMINGS, TEST_AMPLITUDES, 0);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM);
    }

    @Test
    public void testWaveformNotEqualsDifferentTimingArrayValue() {
        long[] newTimings = Arrays.copyOf(TEST_TIMINGS, TEST_TIMINGS.length);
        newTimings[0] = 200;
        VibrationEffect otherEffect =
                VibrationEffect.createWaveform(newTimings, TEST_AMPLITUDES, -1);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM);
    }

    @Test
    public void testWaveformNotEqualsDifferentAmplitudeArrayValue() {
        int[] newAmplitudes = Arrays.copyOf(TEST_AMPLITUDES, TEST_AMPLITUDES.length);
        newAmplitudes[0] = 1;
        VibrationEffect otherEffect =
                VibrationEffect.createWaveform(TEST_TIMINGS, newAmplitudes, -1);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM);
    }

    @Test
    public void testWaveformNotEqualsDifferentArrayLength() {
        long[] newTimings = Arrays.copyOfRange(TEST_TIMINGS, 0, TEST_TIMINGS.length - 1);
        int[] newAmplitudes = Arrays.copyOfRange(TEST_AMPLITUDES, 0, TEST_AMPLITUDES.length -1);
        VibrationEffect otherEffect =
                VibrationEffect.createWaveform(newTimings, newAmplitudes, -1);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM);
    }

    @Test
    public void testWaveformWithNoAmplitudesEquals() {
        VibrationEffect otherEffect = VibrationEffect.createWaveform(TEST_TIMINGS, -1);
        assertThat(otherEffect).isEqualTo(TEST_WAVEFORM_NO_AMPLITUDES);
        assertThat(otherEffect.hashCode()).isEqualTo(TEST_WAVEFORM_NO_AMPLITUDES.hashCode());
    }

    @Test
    public void testWaveformWithNoAmplitudesNotEqualsDifferentRepeatIndex() {
        VibrationEffect otherEffect = VibrationEffect.createWaveform(TEST_TIMINGS, 0);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM_NO_AMPLITUDES);
    }

    @Test
    public void testWaveformWithNoAmplitudesNotEqualsDifferentArrayLength() {
        long[] newTimings = Arrays.copyOfRange(TEST_TIMINGS, 0, TEST_TIMINGS.length - 1);
        VibrationEffect otherEffect = VibrationEffect.createWaveform(newTimings, -1);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM_NO_AMPLITUDES);
    }

    @Test
    public void testWaveformWithNoAmplitudesNotEqualsDifferentTimingValue() {
        long[] newTimings = Arrays.copyOf(TEST_TIMINGS, TEST_TIMINGS.length);
        newTimings[0] = 1;
        VibrationEffect otherEffect = VibrationEffect.createWaveform(newTimings, -1);
        assertThat(otherEffect).isNotEqualTo(TEST_WAVEFORM_NO_AMPLITUDES);
    }

    @Test
    public void testParcelingOneShot() {
        Parcel p = Parcel.obtain();
        TEST_ONE_SHOT.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(TEST_ONE_SHOT);
    }

    @Test
    public void testParcelingWaveForm() {
        Parcel p = Parcel.obtain();
        TEST_WAVEFORM.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(TEST_WAVEFORM);
    }

    @Test
    public void testParcelingPrebaked() {
        Parcel p = Parcel.obtain();
        TEST_PREBAKED.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(TEST_PREBAKED);
    }

    @Test
    public void testParcelingComposed() {
        Parcel p = Parcel.obtain();
        TEST_COMPOSED.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(TEST_COMPOSED);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testParcelingBasicEnvelopeEffects() {
        Parcel p = Parcel.obtain();
        VibrationEffect testBasicEnvelope = getTestBasicEnvelope();
        testBasicEnvelope.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(testBasicEnvelope);
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testParcelingWaveformEnvelopeEffects() {
        Parcel p = Parcel.obtain();
        VibrationEffect testWaveformEnvelope = getTestWaveformEnvelope();
        testWaveformEnvelope.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(testWaveformEnvelope);
    }

    @Test
    public void testParcelingVendorEffect() {
        Parcel p = Parcel.obtain();
        TEST_VENDOR.writeToParcel(p, 0);
        p.setDataPosition(0);
        VibrationEffect parceledEffect = VibrationEffect.CREATOR.createFromParcel(p);
        assertThat(parceledEffect).isEqualTo(TEST_VENDOR);
    }

    @Test
    public void testDescribeContents() {
        TEST_ONE_SHOT.describeContents();
        TEST_WAVEFORM.describeContents();
        TEST_PREBAKED.describeContents();
        TEST_COMPOSED.describeContents();
        TEST_VENDOR.describeContents();
    }

    @Test
    public void testStartComposition() {
        VibrationEffect.Composition first = VibrationEffect.startComposition();
        VibrationEffect.Composition other = VibrationEffect.startComposition();
        assertThat(first).isNotEqualTo(other);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect#getEvents"})
    public void testGetEvents() throws Exception {
        VibrationEffect primitiveEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 10)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f, 20)
                .compose();

        List<VibrationEffect.Event> primitiveEvents = primitiveEffect.getEvents();
        assertThat(primitiveEvents).hasSize(2);

        assertThat(primitiveEvents.get(0).getStartTimeMillis()).isEqualTo(0);
        assertPresetId(
                VibrationEffect.Composition.PRIMITIVE_CLICK, primitiveEvents.get(0).getEffect(), 0);

        // Click estimate is 12ms + 20ms delay = 32ms
        assertThat(primitiveEvents.get(1).getStartTimeMillis()).isEqualTo(32);
        assertPresetId(
                VibrationEffect.Composition.PRIMITIVE_TICK, primitiveEvents.get(1).getEffect(), 0);

        // Mixed types using Builder
        VibrationEffect oneShot = VibrationEffect.createOneShot(100, 255);
        VibrationEffect waveform = VibrationEffect.createWaveform(
                new long[]{10, 20}, new int[]{100, 200}, -1);
        VibrationEffect predefined = VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
        VibrationEffect.Envelope envelope = VibrationEffect.Envelope.create(
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .addControlPoint(0.5f, 100f, 50)
                        .addControlPoint(0.0f, 100f, 50));

        VibrationEffect mixedEffect = new VibrationEffect.Builder()
                .addEvents(0, oneShot.getEvents())
                .addEvents(200, waveform.getEvents())
                .addEvents(400, predefined.getEvents())
                .addEnvelope(600, envelope)
                .build();

        List<VibrationEffect.Event> mixedEvents = mixedEffect.getEvents();
        assertThat(mixedEvents).hasSize(4);

        assertThat(mixedEvents.get(0).getStartTimeMillis()).isEqualTo(0);
        assertAmplitude(1.0f, mixedEvents.get(0).getEffect(), 0);

        assertThat(mixedEvents.get(1).getStartTimeMillis()).isEqualTo(200);
        assertAmplitude(100f / 255f, mixedEvents.get(1).getEffect(), 0);
        assertAmplitude(200f / 255f, mixedEvents.get(1).getEffect(), 1);

        assertThat(mixedEvents.get(2).getStartTimeMillis()).isEqualTo(400);
        assertPrebakedEffectId(VibrationEffect.EFFECT_CLICK, mixedEvents.get(2).getEffect(), 0);

        assertThat(mixedEvents.get(3).getStartTimeMillis()).isEqualTo(600);
        assertThat(mixedEvents.get(3).getEffect().getDuration()).isEqualTo(100);
        assertPwleSegment(mixedEvents.get(3).getEffect(), 0);
        assertPwleSegment(mixedEvents.get(3).getEffect(), 1);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addPreset",
            "android.os.VibrationEffect.Builder#build"})
    public void testBuilderAddPreset() throws Exception {
        VibrationEffect.Preset preset = VibrationEffect.Preset.create(
                VibrationEffect.Preset.PRESET_CLICK, 0.8f);
        VibrationEffect effect = new VibrationEffect.Builder()
                .addPreset(100, preset)
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(1);
        VibrationEffectSegment segment = composed.getSegments().get(0);
        assertThat(segment).isInstanceOf(PresetSegment.class);
        PresetSegment presetSegment = (PresetSegment) segment;
        assertThat(presetSegment.getPresetId())
                .isEqualTo(VibrationEffect.Composition.PRIMITIVE_CLICK);
        assertThat(presetSegment.getScale()).isEqualTo(0.8f);
        assertThat(presetSegment.getStartTimeMillis()).isEqualTo(100);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addEnvelope",
            "android.os.VibrationEffect.Builder#build",
            "android.os.VibrationEffect.Envelope#create"})
    public void testBuilderAddEnvelope() throws Exception {
        VibrationEffect.Envelope envelope = VibrationEffect.Envelope.create(
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .addControlPoint(0.5f, 100f, 50)
                        .addControlPoint(0.0f, 100f, 50));
        VibrationEffect effect = new VibrationEffect.Builder()
                .addEnvelope(200, envelope)
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(2);
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(200);
        assertThat(composed.getSegments().get(1).getStartTimeMillis()).isEqualTo(-1);
    }

    @Test
    @RequiresFlagsEnabled({FLAG_COMPOSITION_API, FLAG_NORMALIZED_PWLE_EFFECTS})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope#create"})
    public void testEnvelopeCreateWithBasicEnvelopeBuilder() {
        VibrationEffect.Envelope envelope = VibrationEffect.Envelope.create(
                new VibrationEffect.BasicEnvelopeBuilder()
                        .addControlPoint(
                                /*intensity=*/ 0.2f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                        .addControlPoint(
                                /*intensity=*/ 0.5f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 100)
                        .addControlPoint(
                                /*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 50));
        VibrationEffect effect = new VibrationEffect.Builder()
                .addEnvelope(100, envelope)
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(3);
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(100);
        assertThat(composed.getSegments().get(1).getStartTimeMillis()).isEqualTo(-1);
        assertThat(composed.getSegments().get(2).getStartTimeMillis()).isEqualTo(-1);

        assertArrayEquals(new long[]{20, 100, 50}, getTimings(effect));
        assertIntensity(0.0f, 0.2f, effect, 0);
        assertIntensity(0.2f, 0.5f, effect, 1);
        assertIntensity(0.5f, 0.0f, effect, 2);
        assertSharpness(0.2f, 0.2f, effect, 0);
        assertSharpness(0.2f, 0.5f, effect, 1);
        assertSharpness(0.5f, 0.2f, effect, 2);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addEvents",
            "android.os.VibrationEffect.Builder#build"})
    public void testBuilderAddEvents() throws Exception {
        VibrationEffect effect1 = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .compose();
        List<VibrationEffect.Event> events = effect1.getEvents();

        VibrationEffect effect2 = new VibrationEffect.Builder()
                .addEvents(500, events)
                .build();

        assertThat(effect2).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect2;
        assertThat(composed.getSegments()).hasSize(1);
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(500);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addEvents",
            "android.os.VibrationEffect.Builder#build"})
    public void testBuilderAddEvents_withPause() throws Exception {
        VibrationEffect effectWithPause = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 1f, 50)
                .compose();
        List<VibrationEffect.Event> events = effectWithPause.getEvents();

        VibrationEffect effect = new VibrationEffect.Builder()
                .addEvents(100, events)
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(2);
        // First primitive starts at 100ms
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(100);
        // Second primitive starts at 162ms = 100ms (initial offset) + 12ms + 50ms (pause delay).
        // The 12ms is the estimated duration of PRIMITIVE_CLICK defined in
        // VibrationEffect.getEstimatedPrimitiveDuration(PRIMITIVE_CLICK).
        assertThat(composed.getSegments().get(1).getStartTimeMillis()).isEqualTo(162);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addEvents",
            "android.os.VibrationEffect.Builder#build"})
    public void testBuilderAddEvents_withRelativeDelay() throws Exception {
        VibrationEffect effectWithRelativeDelay = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 1f, 150,
                        VibrationEffect.Composition.DELAY_TYPE_RELATIVE_START_OFFSET)
                .compose();
        List<VibrationEffect.Event> events = effectWithRelativeDelay.getEvents();

        VibrationEffect effect = new VibrationEffect.Builder()
                .addEvents(100, events)
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(2);
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(100);
        assertThat(composed.getSegments().get(1).getStartTimeMillis()).isEqualTo(250);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect#getEvents"})
    public void testBuilderGetEvents_isImmutable() throws Exception {
        VibrationEffect effect = new VibrationEffect.Builder()
                .addPreset(100, VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK))
                .build();
        List<VibrationEffect.Event> events = effect.getEvents();

        assertThrows(UnsupportedOperationException.class,
                () -> events.add(events.get(0)));
        assertThrows(UnsupportedOperationException.class, events::clear);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#build"})
    public void testBuilderWithEffectConstructor() throws Exception {
        VibrationEffect baseEffect = VibrationEffect.createOneShot(100, 100);
        VibrationEffect effect = new VibrationEffect.Builder(baseEffect)
                .addPreset(200, VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_TICK))
                .build();

        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(composed.getSegments()).hasSize(2);
        assertThat(composed.getSegments().get(0).getStartTimeMillis()).isEqualTo(0);
        assertThat(composed.getSegments().get(1).getStartTimeMillis()).isEqualTo(200);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#setRepeatingEffect",
            "android.os.VibrationEffect.Composed#getRepeatingDurationMillis"})
    public void testBuilderSetRepeatingEffect() throws Exception {
        VibrationEffect repeatingEffect = VibrationEffect.createWaveform(
                new long[]{10, 20}, new int[]{100, 200}, -1);
        VibrationEffect builtEffect = new VibrationEffect.Builder()
                .addPreset(100, VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK))
                .setRepeatingEffect(200, repeatingEffect, 1000)
                .build();

        assertThat(builtEffect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) builtEffect;
        assertThat(composed.getSegments()).hasSize(3); // 1 preset + 2 from repeatingEffect
        assertThat(composed.getRepeatIndex()).isEqualTo(1);
        assertThat(composed.getRepeatingDurationMillis()).isEqualTo(1000);
        assertThat(composed.getDuration()).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#setRepeatingEffect"})
    public void testBuilderSetRepeatingEffectValidationFails() throws Exception {
        VibrationEffect effect = VibrationEffect.createWaveform(
                new long[]{10}, new int[]{100}, -1);
        VibrationEffect.Builder builder = new VibrationEffect.Builder()
                .setRepeatingEffect(100, effect, 1000);

        // Cannot add more elements after setRepeatingEffect
        assertThrows(IllegalStateException.class,
                () -> builder.addPreset(200,
                        VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK)));
        assertThrows(IllegalStateException.class,
                () -> builder.addEnvelope(200, VibrationEffect.Envelope.create(
                        new VibrationEffect.WaveformEnvelopeBuilder()
                                .addControlPoint(1f, 100f, 100))));
        assertThrows(IllegalStateException.class,
                () -> builder.addEvents(200, effect.getEvents()));
        assertThrows(IllegalStateException.class,
                () -> builder.setRepeatingEffect(200, effect, 1000));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    public void testBuilderOverlapFails() {
        VibrationEffect.Envelope envelope = VibrationEffect.Envelope.create(
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .addControlPoint(1.0f, 100f, 100)); // Ends at 100ms

        VibrationEffect.Builder builder = new VibrationEffect.Builder()
                .addEnvelope(0, envelope);

        // Starts at 50ms, overlaps with envelope [0, 100]
        assertThrows(IllegalArgumentException.class,
                () -> builder.addPreset(50, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_CLICK)));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    public void testBuilderEmptyFails() {
        assertThrows(IllegalStateException.class, () -> new VibrationEffect.Builder().build());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    public void testBuilderNonIncreasingStartTimesFails() {
        VibrationEffect.Builder builder = new VibrationEffect.Builder()
                .addPreset(100, VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK));

        assertThrows(IllegalArgumentException.class,
                () -> builder.addPreset(50, VibrationEffect.Preset.create(
                        VibrationEffect.Preset.PRESET_TICK)));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Builder#addEvents",
            "android.os.VibrationEffect.Builder#addPreset",
            "android.os.VibrationEffect.Builder#addEnvelope",
            "android.os.VibrationEffect.Builder#setRepeatingEffect"})
    public void testBuilderValidationFails() {
        VibrationEffect.Builder builder = new VibrationEffect.Builder();
        VibrationEffect effect = VibrationEffect.createOneShot(100, 100);

        // Builder(effect) null check
        assertThrows(NullPointerException.class, () -> new VibrationEffect.Builder(null));

        // addEvents validation
        assertThrows(NullPointerException.class, () -> builder.addEvents(0, null));
        assertThrows(
                IllegalArgumentException.class, () -> builder.addEvents(-1, effect.getEvents()));

        // addPreset validation
        assertThrows(NullPointerException.class, () -> builder.addPreset(0, null));

        // addEnvelope validation
        assertThrows(NullPointerException.class, () -> builder.addEnvelope(0, null));

        // setRepeatingEffect validation
        assertThrows(NullPointerException.class,
                () -> builder.setRepeatingEffect(0, null, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> builder.setRepeatingEffect(-1, effect, 1000));
        assertThrows(IllegalArgumentException.class,
                () -> builder.setRepeatingEffect(0, effect, 0));
        assertThrows(IllegalArgumentException.class,
                () -> builder.setRepeatingEffect(0, effect, -1));
    }

    @Test
    @RequiresFlagsEnabled(FLAG_COMPOSITION_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Preset#create"})
    public void testPresetCreateValidationFails() {
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK, -0.1f));
        assertThrows(IllegalArgumentException.class,
                () -> VibrationEffect.Preset.create(VibrationEffect.Preset.PRESET_CLICK, 1.1f));
    }

    @Test
    public void testComposed() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.5f, 10)
                .compose();

        assertThat(effect.getDuration()).isEqualTo(-1);
        assertPrimitiveId(VibrationEffect.Composition.PRIMITIVE_TICK, effect, 0);
        assertPrimitiveId(VibrationEffect.Composition.PRIMITIVE_CLICK, effect, 1);
    }

    @Test
    public void testComposedEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f, 10)
                .compose();

        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1f, 0)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f, 10)
                .compose();
        assertThat(effect).isEqualTo(otherEffect);
        assertThat(effect.hashCode()).isEqualTo(otherEffect.hashCode());
    }

    @Test
    public void testComposedDifferentPrimitivesNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDifferentScaleNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.4f)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.5f)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDifferentDelayNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 10)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 100)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDifferentDelayTypeNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 10,
                        VibrationEffect.Composition.DELAY_TYPE_PAUSE)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.8f, 10,
                        VibrationEffect.Composition.DELAY_TYPE_RELATIVE_START_OFFSET)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDifferentOrderNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDifferentNumberOfPrimitivesNotEquals() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .compose();
        VibrationEffect otherEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK)
                .compose();
        assertThat(effect).isNotEqualTo(otherEffect);
    }

    @Test
    public void testComposedDuration() {
        VibrationEffect effect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.5f, 1000)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .compose();
        assertThat(effect.getDuration()).isEqualTo(-1);
    }

    @Test(expected = IllegalStateException.class)
    public void testComposeEmptyCompositionIsInvalid() {
        VibrationEffect.startComposition().compose();
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect#createRepeatingEffect"})
    public void testCreateRepeatingEffect() {
        VibrationEffect repeatingEffect = VibrationEffect.createRepeatingEffect(TEST_ONE_SHOT,
                TEST_WAVEFORM);
        assertThat(repeatingEffect.getDuration()).isEqualTo(Long.MAX_VALUE);
        assertThat(getRepeatIndex(repeatingEffect)).isEqualTo(1);
        assertAmplitude(TEST_FLOAT_AMPLITUDE, repeatingEffect, 0);
        assertAmplitude(TEST_FLOAT_AMPLITUDES[0], repeatingEffect, 1);
        assertAmplitude(TEST_FLOAT_AMPLITUDES[1], repeatingEffect, 2);
        assertAmplitude(TEST_FLOAT_AMPLITUDES[2], repeatingEffect, 3);

        VibrationEffect envelopeEffect = new VibrationEffect.WaveformEnvelopeBuilder()
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(0.0f, 100.0f, 20)
                .addControlPoint(0.5f, 150.0f, 100)
                .addControlPoint(1.0f, 200.0f, 100)
                .addControlPoint(0.2f, 150.0f, 50)
                .build();
        VibrationEffect primitiveEffect = VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK)
                .compose();
        repeatingEffect = VibrationEffect.createRepeatingEffect(primitiveEffect, envelopeEffect);
        assertThat(repeatingEffect.getDuration()).isEqualTo(Long.MAX_VALUE);
        assertThat(getRepeatIndex(repeatingEffect)).isEqualTo(1);
        assertPrimitiveId(VibrationEffect.Composition.PRIMITIVE_TICK, repeatingEffect, 0);
        assertPwleSegment(repeatingEffect, 1);

        repeatingEffect = VibrationEffect.createRepeatingEffect(
                VibrationEffect.get(VibrationEffect.EFFECT_THUD));
        assertThat(repeatingEffect.getDuration()).isEqualTo(Long.MAX_VALUE);
        assertPrebakedEffectId(VibrationEffect.EFFECT_THUD, repeatingEffect, 0);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect#createRepeatingEffect"})
    public void testCreateRepeatingEffectWithRepeatingEffectIsInvalid() {
        VibrationEffect repeatingEffect = VibrationEffect.createRepeatingEffect(TEST_WAVEFORM);
        VibrationEffect.createRepeatingEffect(repeatingEffect);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect#createRepeatingEffect"})
    public void testCreateRepeatingEffectWithPreambleAndRepeatingEffectIsInvalid() {
        VibrationEffect repeatingEffect = VibrationEffect.createRepeatingEffect(TEST_ONE_SHOT,
                TEST_WAVEFORM);
        // RepeatingEffect is already created as repeating.
        VibrationEffect.createRepeatingEffect(TEST_ONE_SHOT, repeatingEffect);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(Flags.FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect#createRepeatingEffect"})
    public void testCreateRepeatingEffectWithRepeatingPreambleIsInvalid() {
        VibrationEffect repeatingEffect = VibrationEffect.createRepeatingEffect(TEST_ONE_SHOT,
                TEST_WAVEFORM);
        VibrationEffect.createRepeatingEffect(repeatingEffect, TEST_WAVEFORM);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testWaveformEnvelopeDescribeContents() {
        getTestWaveformEnvelope().describeContents();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testBasicEnvelopeDescribeContents() {
        getTestBasicEnvelope().describeContents();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    public void testBeatingEnvelopeDescribeContents() {
        getTestBeatingEnvelope().describeContents();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilder() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(0.0f, 100.0f, 20)
                .addControlPoint(0.5f, 150.0f, 100)
                .addControlPoint(1.0f, 200.0f, 100)
                .addControlPoint(0.2f, 150.0f, 50)
                .build();

        assertArrayEquals(new long[]{20, 100, 100, 50}, getTimings(effect));
        assertPwleAmplitude(0.0f, 0.0f, effect, 0);
        assertPwleAmplitude(0.0f, 0.5f, effect, 1);
        assertPwleAmplitude(0.5f, 1.0f, effect, 2);
        assertPwleAmplitude(1.0f, 0.2f, effect, 3);

        assertPwleFrequency(100f, 100f, effect, 0);
        assertPwleFrequency(100f, 150f, effect, 1);
        assertPwleFrequency(150f, 200f, effect, 2);
        assertPwleFrequency(200f, 150f, effect, 3);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequency() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 60)
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(0.0f, 100.0f, 20)
                .addControlPoint(0.5f, 150.0f, 100)
                .addControlPoint(1.0f, 200.0f, 100)
                .addControlPoint(0.2f, 150.0f, 50)
                .build();

        assertArrayEquals(new long[]{20, 100, 100, 50}, getTimings(effect));
        assertPwleAmplitude(0.0f, 0.0f, effect, 0);
        assertPwleAmplitude(0.0f, 0.5f, effect, 1);
        assertPwleAmplitude(0.5f, 1.0f, effect, 2);
        assertPwleAmplitude(1.0f, 0.2f, effect, 3);

        assertPwleFrequency(60f,  100f, effect, 0);
        assertPwleFrequency(100f, 150f, effect, 1);
        assertPwleFrequency(150f, 200f, effect, 2);
        assertPwleFrequency(200f, 150f, effect, 3);

        // Setting initial frequency at any point should produce the expected segments.
        effect = new VibrationEffect.WaveformEnvelopeBuilder()
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(0.0f, 100.0f, 20)
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 60)
                .addControlPoint(0.5f, 150.0f, 100)
                .build();

        assertArrayEquals(new long[]{20, 100}, getTimings(effect));
        assertPwleAmplitude(0.0f, 0.0f, effect, 0);
        assertPwleAmplitude(0.0f, 0.5f, effect, 1);

        assertPwleFrequency(60f,  100f, effect, 0);
        assertPwleFrequency(100f, 150f, effect, 1);

        effect = new VibrationEffect.WaveformEnvelopeBuilder()
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(1.0f, 200.0f, 100)
                .addControlPoint(0.2f, 150.0f, 50)
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 60)
                .build();

        assertArrayEquals(new long[]{100, 50}, getTimings(effect));
        assertPwleAmplitude(0.0f, 1.0f, effect, 0);
        assertPwleAmplitude(1.0f, 0.2f, effect, 1);

        assertPwleFrequency(60f, 200f, effect, 0);
        assertPwleFrequency(200f, 150f, effect, 1);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderEquals() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();

        VibrationEffect other = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();

        assertThat(other).isEqualTo(effect);
        assertThat(other.hashCode()).isEqualTo(effect.hashCode());

        effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/30)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .build();

        other = new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 30)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .build();

        assertThat(other).isEqualTo(effect);
        assertThat(other.hashCode()).isEqualTo(effect.hashCode());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderNotEqualsDifferentNumberOfPoints() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();

        VibrationEffect other = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 80)
                .build();
        assertThat(other).isNotEqualTo(effect);

        VibrationEffect otherWithInitialFrequency =
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .setInitialFrequencyHz(/* initialFrequencyHz= */ 30)
                        // amplitude, frequencyHz, durationMillis
                        .addControlPoint(0.0f, 60f, 20)
                        .addControlPoint(0.3f, 100f, 50)
                        .addControlPoint(0.4f, 120f, 80)
                        .addControlPoint(0.0f, 120f, 40)
                        .build();
        assertThat(otherWithInitialFrequency).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderNotEqualsDifferentAmplitudes() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect other = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.1f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialFrequency =
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .setInitialFrequencyHz(/* initialFrequencyHz= */ 30)
                        // amplitude, frequencyHz, durationMillis
                        .addControlPoint(0.4f, 120f, 50)
                        .addControlPoint(0.0f, 120f, 40)
                        .build();
        assertThat(otherWithInitialFrequency).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderNotEqualsDifferentFrequency() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect other = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 121f, /*durationMillis=*/ 40)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialFrequency =
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .setInitialFrequencyHz(/* initialFrequencyHz= */ 40)
                        // amplitude, frequencyHz, durationMillis
                        .addControlPoint(0.4f, 120f, 50)
                        .addControlPoint(0.0f, 120f, 40)
                        .build();

        assertThat(otherWithInitialFrequency).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderNotEqualsDifferentDuration() {
        VibrationEffect effect = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect other = new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 50)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialFrequency =
                new VibrationEffect.WaveformEnvelopeBuilder()
                        .setInitialFrequencyHz(/* initialFrequencyHz= */ 30)
                        // amplitude, frequencyHz, durationMillis
                        .addControlPoint(0.4f, 120f, 50)
                        .addControlPoint(0.0f, 120f, 40)
                        .build();

        assertThat(otherWithInitialFrequency).isNotEqualTo(effect);
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderEmptyBuilderIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder().build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderNegativeAmplitudeIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(-0.1f, 100f, 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderOutOfRangeAmplitudeIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 1.1f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderZeroFrequencyIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 0.0f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderZeroDurationIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 0)
                .build();
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyEmptyBuilderIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 30).build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyNegativeAmplitudeIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 30)
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(-0.1f, 100f, 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyOutOfRangeAmplitudeIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 30)
                .addControlPoint(/*amplitude=*/ 1.1f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyNegativeFrequencyIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ -1.0f)
                .addControlPoint(/*amplitude=*/ 1.0f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyZeroFrequencyIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 0.0f)
                //amplitude, frequencyHz, durationMillis
                .addControlPoint(0.4f, 30.0f, 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.WaveformEnvelopeBuilder#addControlPoint",
            "VibrationEffect.WaveformEnvelopeBuilder#setInitialFrequencyHz",
            "VibrationEffect.WaveformEnvelopeBuilder#build"})
    public void testWaveformEnvelopeBuilderWithInitialFrequencyZeroDurationIsInvalid() {
        new VibrationEffect.WaveformEnvelopeBuilder()
                .setInitialFrequencyHz(/*initialFrequencyHz=*/ 30)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 0)
                .build();
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilder() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.2f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.5f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 100)
                .addControlPoint(/*intensity=*/ 1.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 100)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 50)
                .build();

        assertArrayEquals(new long[]{20, 100, 100, 50}, getTimings(effect));
        assertIntensity(0.0f, 0.2f, effect, 0);
        assertIntensity(0.2f, 0.5f, effect, 1);
        assertIntensity(0.5f, 1.0f, effect, 2);
        assertIntensity(1.0f, 0.0f, effect, 3);

        assertSharpness(0.2f, 0.2f, effect, 0);
        assertSharpness(0.2f, 0.5f, effect, 1);
        assertSharpness(0.5f, 0.5f, effect, 2);
        assertSharpness(0.5f, 0.2f, effect, 3);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderWithInitialSharpness() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                .addControlPoint(/*intensity=*/ 0.2f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.5f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 100)
                .addControlPoint(/*intensity=*/ 1.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 100)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 50)
                .build();

        assertArrayEquals(new long[]{20, 100, 100, 50}, getTimings(effect));
        assertIntensity(0.0f, 0.2f, effect, 0);
        assertIntensity(0.2f, 0.5f, effect, 1);
        assertIntensity(0.5f, 1.0f, effect, 2);
        assertIntensity(1.0f, 0.0f, effect, 3);

        assertSharpness(0.1f, 0.2f, effect, 0);
        assertSharpness(0.2f, 0.5f, effect, 1);
        assertSharpness(0.5f, 0.5f, effect, 2);
        assertSharpness(0.5f, 0.2f, effect, 3);

        // Setting initial sharpness at any point should produce the expected segments.
        effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.2f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 50)
                .build();
        assertArrayEquals(new long[]{20, 50}, getTimings(effect));
        assertIntensity(0.0f, 0.2f, effect, 0);
        assertIntensity(0.2f, 0.0f, effect, 1);

        assertSharpness(0.1f, 0.2f, effect, 0);
        assertSharpness(0.2f, 0.2f, effect, 1);

        effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.2f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 50)
                .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                .build();
        assertArrayEquals(new long[]{20, 50}, getTimings(effect));
        assertIntensity(0.0f, 0.2f, effect, 0);
        assertIntensity(0.2f, 0.0f, effect, 1);

        assertSharpness(0.1f, 0.2f, effect, 0);
        assertSharpness(0.2f, 0.2f, effect, 1);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderEquals() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 80)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 40)
                .build();

        VibrationEffect other = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 80)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 40)
                .build();

        assertThat(other).isEqualTo(effect);
        assertThat(other.hashCode()).isEqualTo(effect.hashCode());

        effect = new VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(/*initialSharpness=*/ 0.3f)
                .addControlPoint(/*intensity=*/ 0.5f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.8f, /*durationMillis=*/ 50)
                .build();

        other = new VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(/*initialSharpness=*/ 0.3f)
                .addControlPoint(/*intensity=*/ 0.5f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.8f, /*durationMillis=*/ 50)
                .build();

        assertThat(other).isEqualTo(effect);
        assertThat(other.hashCode()).isEqualTo(effect.hashCode());
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNotEqualsDifferentNumberOfPoints() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 80)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 40)
                .build();

        VibrationEffect other = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 40)
                .build();
        assertThat(other).isNotEqualTo(effect);

        VibrationEffect otherWithInitialSharpness =
                new VibrationEffect.BasicEnvelopeBuilder()
                        .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                        // intensity, sharpness, durationMillis
                        .addControlPoint(0.0f, 0.2f, 20)
                        .addControlPoint(0.3f, 0.5f, 50)
                        .addControlPoint(0.4f, 0.5f, 80)
                        .addControlPoint(0.0f, 0.2f, 40)
                        .build();
        assertThat(otherWithInitialSharpness).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNotEqualsDifferentIntensity() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect other = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialSharpness =
                new VibrationEffect.BasicEnvelopeBuilder()
                        .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                        // intensity, sharpness, durationMillis
                        .addControlPoint(0.4f, 0.2f, 20)
                        .addControlPoint(0.0f, 0.5f, 50)
                        .build();
        assertThat(otherWithInitialSharpness).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNotEqualsDifferentSharpness() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect other = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.4f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialSharpness =
                new VibrationEffect.BasicEnvelopeBuilder()
                        .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                        // intensity, sharpness, durationMillis
                        .addControlPoint(0.3f, 0.2f, 20)
                        .addControlPoint(0.0f, 0.5f, 50)
                        .build();
        assertThat(otherWithInitialSharpness).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNotEqualsDifferentDuration() {
        VibrationEffect effect = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect other = new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 21)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
        assertThat(effect).isNotEqualTo(other);

        VibrationEffect otherWithInitialSharpness =
                new VibrationEffect.BasicEnvelopeBuilder()
                        .setInitialSharpness(/*initialSharpness=*/ 0.1f)
                        // intensity, sharpness, durationMillis
                        .addControlPoint(0.3f, 0.2f, 20)
                        .addControlPoint(0.0f, 0.5f, 51)
                        .build();
        assertThat(otherWithInitialSharpness).isNotEqualTo(effect);
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderEmptyBuilderIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder().build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNegativeIntensityIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ -0.1f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderOutOfRangeIntensityIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 1.1f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderNegativeSharpnessIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.1f, /*sharpness=*/ -0.1f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderOutOfRangeSharpnessIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.1f, /*sharpness=*/ 1.1f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 50)
                .build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderZeroDurationIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.1f, /*sharpness=*/ 1.1f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 0)
                .build();
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testBasicEnvelopeBuilderWithInitialSharpnessEmptyBuilderIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(/*initialSharpness=*/ 0.3f).build();
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    @ApiTest(apis = {"VibrationEffect.BasicEnvelopeBuilder#setInitialSharpness",
            "VibrationEffect.BasicEnvelopeBuilder#addControlPoint",
            "VibrationEffect.BasicEnvelopeBuilder#build"})
    public void testSBasicEnvelopeBuilderWithInitialSharpnessNegativeSharpnessIsInvalid() {
        new VibrationEffect.BasicEnvelopeBuilder()
                .setInitialSharpness(/*initialSharpness=*/ -0.3f)
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.1f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.5f, /*durationMillis=*/ 30)
                .build();
    }

    @Test
    @RequiresFlagsEnabled({FLAG_BEATING_EFFECT_API, FLAG_COMPOSITION_API})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilder() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.5f, /*durationMillis=*/ 100)
                .addControlPoint(/*amplitudeScale=*/ 1.0f, /*durationMillis=*/ 100)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 50)
                .build();

        VibrationEffect effect = new VibrationEffect.Builder().addEnvelope(0, envelope).build();

        assertArrayEquals(new long[]{20, 100, 100, 50}, getTimings(effect));
        assertBeatingAmplitudeScale(0.0f, 0.2f, effect, 0);
        assertBeatingAmplitudeScale(0.2f, 0.5f, effect, 1);
        assertBeatingAmplitudeScale(0.5f, 1.0f, effect, 2);
        assertBeatingAmplitudeScale(1.0f, 0.0f, effect, 3);

        assertBeatingSharpness(0.5f, effect, 0);
        assertBeatingSharpness(0.5f, effect, 1);
        assertBeatingSharpness(0.5f, effect, 2);
        assertBeatingSharpness(0.5f, effect, 3);

        assertBeatsPerSecond(5.0f, effect, 0);
        assertBeatsPerSecond(5.0f, effect, 1);
        assertBeatsPerSecond(5.0f, effect, 2);
        assertBeatsPerSecond(5.0f, effect, 3);
    }

    @Test
    @RequiresFlagsEnabled({FLAG_BEATING_EFFECT_API, FLAG_COMPOSITION_API})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderEquals() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitudeScale=*/ 0.4f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect effect = new VibrationEffect.Builder().addEnvelope(0, envelope).build();

        VibrationEffect.Envelope otherEnvelope =
                new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                        /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitudeScale=*/ 0.4f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect other = new VibrationEffect.Builder().addEnvelope(0, otherEnvelope).build();

        assertThat(other).isEqualTo(effect);
        assertThat(other.hashCode()).isEqualTo(effect.hashCode());
    }

    @Test
    @RequiresFlagsEnabled({FLAG_BEATING_EFFECT_API, FLAG_COMPOSITION_API})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderNotEqualsDifferentNumberOfPoints() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitudeScale=*/ 0.4f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect effect = new VibrationEffect.Builder().addEnvelope(0, envelope).build();

        VibrationEffect.Envelope otherEnvelope =
                new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                        /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 40)
                .build();
        VibrationEffect other = new VibrationEffect.Builder().addEnvelope(0, otherEnvelope).build();

        assertThat(other).isNotEqualTo(effect);
    }

    @Test
    @RequiresFlagsEnabled({FLAG_BEATING_EFFECT_API, FLAG_COMPOSITION_API})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderNotEqualsDifferentAmplitudeScale() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect effect = new VibrationEffect.Builder().addEnvelope(0, envelope).build();

        VibrationEffect.Envelope otherEnvelope =
                new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                        /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.4f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect other = new VibrationEffect.Builder().addEnvelope(0, otherEnvelope).build();

        assertThat(effect).isNotEqualTo(other);
    }

    @Test
    @RequiresFlagsEnabled({FLAG_BEATING_EFFECT_API, FLAG_COMPOSITION_API})
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderNotEqualsDifferentDuration() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect effect = new VibrationEffect.Builder().addEnvelope(0, envelope).build();

        VibrationEffect.Envelope otherEnvelope =
                new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                        /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*amplitudeScale=*/ 0.3f, /*durationMillis=*/ 21)
                .addControlPoint(/*amplitudeScale=*/ 0.0f, /*durationMillis=*/ 50)
                .build();
        VibrationEffect other = new VibrationEffect.Builder().addEnvelope(0, otherEnvelope).build();

        assertThat(effect).isNotEqualTo(other);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint"})
    public void testBeatingEnvelopeBuilderNegativeAmplitudeScaleIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(-0.1f, 50);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint"})
    public void testBeatingEnvelopeBuilderOutOfRangeAmplitudeScaleIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(1.1f, 50);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#BeatingEnvelopeBuilder"})
    public void testBeatingEnvelopeBuilderNegativeSharpnessIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ -0.1f, /*beatsPerSecond=*/ 5.0f);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#BeatingEnvelopeBuilder"})
    public void testBeatingEnvelopeBuilderOutOfRangeSharpnessIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 1.1f, /*beatsPerSecond=*/ 5.0f);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#BeatingEnvelopeBuilder"})
    public void testBeatingEnvelopeBuilderZeroBeatsPerSecondIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 0.0f);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#BeatingEnvelopeBuilder"})
    public void testBeatingEnvelopeBuilderNegativeBeatsPerSecondIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ -5.0f);
    }

    @Test(expected = IllegalArgumentException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint"})
    public void testBeatingEnvelopeBuilderZeroDurationIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(0.5f, 0);
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderEmptyBuilderIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .build();
    }

    @Test(expected = IllegalStateException.class)
    @RequiresFlagsEnabled(FLAG_BEATING_EFFECT_API)
    @ApiTest(apis = {"android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#addControlPoint",
            "android.os.VibrationEffect.Envelope.BeatingEnvelopeBuilder#build"})
    public void testBeatingEnvelopeBuilderNonZeroEndAmplitudeScaleIsInvalid() {
        new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(1.0f, 100)
                .build();
    }

    @SuppressWarnings("ReturnValueIgnored")
    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testWaveformEnvelopeToString() {
        getTestWaveformEnvelope().toString();
    }

    @SuppressWarnings("ReturnValueIgnored")
    @Test
    @RequiresFlagsEnabled(FLAG_NORMALIZED_PWLE_EFFECTS)
    public void testBasicEnvelopeToString() {
        getTestBasicEnvelope().toString();
    }

    @Test
    public void testCreateVendorEffect() {
        PersistableBundle vendorData = createTestVendorData();
        VibrationEffect.VendorEffect effect =
                (VibrationEffect.VendorEffect) VibrationEffect.createVendorEffect(vendorData);
        assertThat(effect.getDuration()).isEqualTo(-1);
        assertThat(effect.getVendorData().size()).isEqualTo(vendorData.size());
    }

    @Test(expected = IllegalArgumentException.class)
    public void testCreateVendorEffectEmptyBundleFails() {
        VibrationEffect.createVendorEffect(new PersistableBundle());
    }

    @Test
    public void testVendorEffectEquals() {
        VibrationEffect effect = VibrationEffect.createVendorEffect(createTestVendorData());
        VibrationEffect otherEffect = VibrationEffect.createVendorEffect(createTestVendorData());
        assertThat(otherEffect).isEqualTo(effect);
        assertThat(otherEffect.hashCode()).isEqualTo(effect.hashCode());
    }

    @SuppressWarnings("ReturnValueIgnored")
    @Test
    public void testToString() {
        TEST_ONE_SHOT.toString();
        TEST_WAVEFORM.toString();
        TEST_PREBAKED.toString();
        TEST_COMPOSED.toString();
        TEST_VENDOR.toString();
    }

    private long[] getTimings(VibrationEffect effect) {
        if (effect instanceof VibrationEffect.Composed composed) {
            return composed.getSegments().stream()
                    .mapToLong(VibrationEffectSegment::getDuration)
                    .toArray();
        }
        return null;
    }

    private int getRepeatIndex(VibrationEffect effect) {
        if (effect instanceof VibrationEffect.Composed composed) {
            return composed.getRepeatIndex();
        }
        return -1;
    }

    private void assertPwleSegment(VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        assertThat(composed.getSegments().get(index)).isInstanceOf(PwleSegment.class);
    }

    private void assertPwleAmplitude(float expectedStartAmplitude, float expectedEndAmplitude,
            VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof PwleSegment) {
            assertThat(((PwleSegment) composed.getSegments().get(index)).getStartAmplitude())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedStartAmplitude);
            assertThat(((PwleSegment) composed.getSegments().get(index)).getEndAmplitude())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedEndAmplitude);
        } else {
            fail("Expected a pwle segment at index " + index + " of " + effect);
        }
    }

    private void assertPwleFrequency(float expectedStartFrequency, float expectedEndFrequency,
            VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof PwleSegment) {
            assertThat(((PwleSegment) composed.getSegments().get(index)).getStartFrequencyHz())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedStartFrequency);
            assertThat(((PwleSegment) composed.getSegments().get(index)).getEndFrequencyHz())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedEndFrequency);
        } else {
            fail("Expected a pwle segment at index " + index + " of " + effect);
        }
    }

    private void assertIntensity(float expectedStartIntensity, float expectedEndIntensity,
            VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof BasicPwleSegment) {
            assertThat(((BasicPwleSegment) composed.getSegments().get(index)).getStartIntensity())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedStartIntensity);
            assertThat(((BasicPwleSegment) composed.getSegments().get(index)).getEndIntensity())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedEndIntensity);
        } else {
            fail("Expected a basic pwle segment at index " + index + " of " + effect);
        }
    }

    private void assertSharpness(float expectedStartSharpness, float expectedEndSharpness,
            VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof BasicPwleSegment) {
            assertThat(((BasicPwleSegment) composed.getSegments().get(index)).getStartSharpness())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedStartSharpness);
            assertThat(((BasicPwleSegment) composed.getSegments().get(index)).getEndSharpness())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedEndSharpness);
        } else {
            fail("Expected a basic pwle segment at index " + index + " of " + effect);
        }
    }

    private void assertBeatingAmplitudeScale(float expectedStartAmplitudeScale,
            float expectedEndAmplitudeScale, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof BeatingSegment) {
            BeatingSegment beatingSegment = (BeatingSegment) composed.getSegments().get(index);
            assertThat(beatingSegment.getStartAmplitudeScale())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedStartAmplitudeScale);
            assertThat(beatingSegment.getEndAmplitudeScale())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedEndAmplitudeScale);
        } else {
            fail("Expected a beating segment at index " + index + " of " + effect);
        }
    }

    private void assertBeatingSharpness(float expectedSharpness, VibrationEffect effect,
            int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof BeatingSegment) {
            assertThat(((BeatingSegment) composed.getSegments().get(index)).getSharpness())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedSharpness);
        } else {
            fail("Expected a beating segment at index " + index + " of " + effect);
        }
    }

    private void assertBeatsPerSecond(float expectedBeatsPerSecond, VibrationEffect effect,
            int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof BeatingSegment) {
            assertThat(((BeatingSegment) composed.getSegments().get(index)).getBeatsPerSecond())
                    .isWithin(TEST_TOLERANCE)
                    .of(expectedBeatsPerSecond);
        } else {
            fail("Expected a beating segment at index " + index + " of " + effect);
        }
    }

    private void assertAmplitude(float expected, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        VibrationEffectSegment segment = composed.getSegments().get(index);
        if (segment instanceof StepSegment) {
            assertThat(((StepSegment) composed.getSegments().get(index)).getAmplitude())
                    .isWithin(TEST_TOLERANCE)
                    .of(expected);
        } else {
            fail("Expected a step or ramp segment at index " + index + " of " + effect);
        }
    }

    private void assertPrebakedEffectId(int expected, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        assertThat(composed.getSegments().get(index)).isInstanceOf(PrebakedSegment.class);
        assertThat(((PrebakedSegment) composed.getSegments().get(index)).getEffectId())
                .isEqualTo(expected);
    }

    private void assertShouldFallback(boolean expected, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        assertThat(composed.getSegments().get(index)).isInstanceOf(PrebakedSegment.class);
        assertThat(((PrebakedSegment) composed.getSegments().get(index)).shouldFallback())
                .isEqualTo(expected);
    }

    private void assertPresetId(int expected, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        assertThat(composed.getSegments().get(index)).isInstanceOf(PresetSegment.class);
        assertThat(((PresetSegment) composed.getSegments().get(index)).getPresetId())
                .isEqualTo(expected);
    }

    private void assertPrimitiveId(int expected, VibrationEffect effect, int index) {
        assertThat(effect).isInstanceOf(VibrationEffect.Composed.class);
        VibrationEffect.Composed composed = (VibrationEffect.Composed) effect;
        assertThat(index).isLessThan(composed.getSegments().size());
        assertThat(composed.getSegments().get(index)).isInstanceOf(PrimitiveSegment.class);
        assertThat(((PrimitiveSegment) composed.getSegments().get(index)).getPrimitiveId())
                .isEqualTo(expected);
    }

    private static PersistableBundle createTestVendorData() {
        PersistableBundle vendorData = new PersistableBundle();
        vendorData.putInt("id", 1);
        vendorData.putDouble("scale", 0.5);
        vendorData.putBoolean("loop", false);
        vendorData.putLongArray("amplitudes", new long[] { 0, 255, 128 });
        vendorData.putString("label", "vibration");
        return vendorData;
    }

    private static VibrationEffect getTestWaveformEnvelope() {
        return new VibrationEffect.WaveformEnvelopeBuilder()
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 60f, /*durationMillis=*/ 20)
                .addControlPoint(/*amplitude=*/ 0.3f, /*frequencyHz=*/ 100f, /*durationMillis=*/ 50)
                .addControlPoint(/*amplitude=*/ 0.4f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 80)
                .addControlPoint(/*amplitude=*/ 0.0f, /*frequencyHz=*/ 120f, /*durationMillis=*/ 40)
                .build();
    }

    private static VibrationEffect getTestBasicEnvelope() {
        return new VibrationEffect.BasicEnvelopeBuilder()
                .addControlPoint(/*intensity=*/ 0.1f, /*sharpness=*/ 0.2f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*sharpness=*/ 0.4f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.4f, /*sharpness=*/ 0.4f, /*durationMillis=*/ 80)
                .addControlPoint(/*intensity=*/ 0.0f, /*sharpness=*/ 0.4f, /*durationMillis=*/ 40)
                .build();
    }

    private static VibrationEffect getTestBeatingEnvelope() {
        VibrationEffect.Envelope envelope = new VibrationEffect.Envelope.BeatingEnvelopeBuilder(
                /*sharpness=*/ 0.5f, /*beatsPerSecond=*/ 5.0f)
                .addControlPoint(/*intensity=*/ 0.1f, /*durationMillis=*/ 20)
                .addControlPoint(/*intensity=*/ 0.3f, /*durationMillis=*/ 50)
                .addControlPoint(/*intensity=*/ 0.4f, /*durationMillis=*/ 80)
                .addControlPoint(/*intensity=*/ 0.0f, /*durationMillis=*/ 40)
                .build();
        return new VibrationEffect.Builder().addEnvelope(0, envelope).build();
    }
}

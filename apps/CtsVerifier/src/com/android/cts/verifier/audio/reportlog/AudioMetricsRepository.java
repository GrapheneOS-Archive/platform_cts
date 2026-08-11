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

package com.android.cts.verifier.audio.reportlog;

import android.util.Log;

import androidx.annotation.NonNull;

import com.android.cts.verifier.CtsVerifierReportLog;

import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioMetricsRecord;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo;
import com.google.android.testmetrics.adl.proto.CtsVerifierAudioTestCases.AudioTestInfo.AudioTestHarness;
import com.google.gson.ExclusionStrategy;
import com.google.gson.FieldAttributes;
import com.google.gson.FieldNamingStrategy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSerializationContext;
import com.google.gson.JsonSerializer;
import com.google.protobuf.MessageLite;

import org.json.JSONArray;
import org.json.JSONObject;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Type;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Centralized repository storing and merging audio test metrics directly to disk. Operates
 * statelessly by reading active report logs, deduplicating existing runs in a local map, appending
 * the latest metric, and committing cleanly to disk.
 */
public final class AudioMetricsRepository {
    private static final String TAG = "AudioMetricsRepository";
    public static final String ROOT_METRICS_FIELD_NAME = "audio_metrics_report";

    // Storage Keys
    private static final String KEY_AUDIO_METRICS_RECORDS = "audio_metrics_records";
    private static final String KEY_TEST_INFO = "test_info";
    private static final String KEY_TEST_NAME = "test_name";
    private static final String KEY_DISPLAY_MODE = "display_mode";
    private static final String KEY_TEST_HARNESS = "test_harness";

    // Default Values
    private static final String DEFAULT_UNKNOWN = "unknown";
    private static final String DEFAULT_UNFOLDED = "unfolded";
    private static final String DEFAULT_HARNESS = AudioTestHarness.UNSPECIFIED.name();
    private static final String DEFAULT_CACHE_KEY = "unknown_key";

    // Reflection & Regex Constants
    private static final String SUFFIX_PROTO_FIELD = "_";
    private static final String SUFFIX_PROTO_CASE = "Case_";
    private static final String KEYWORD_NOT_SET = "NOT_SET";
    private static final String PREFIX_GET = "get";
    private static final String PREFIX_HAS = "has";
    private static final String SUFFIX_CASE = "Case";
    private static final String SUFFIX_LIST = "List";
    private static final String SUFFIX_GSON_CASE = "case";
    private static final String SUFFIX_GSON_CASE_UNDERSCORE = "case_";
    private static final String REGEX_CAMEL = "([a-z])([A-Z])";
    private static final String REGEX_DIGIT = "([a-zA-Z])([0-9])";
    private static final String REPLACE_SNAKE = "$1_$2";

    // Exclusion Keywords for Gson
    private static final Set<String> EXCLUDED_FIELD_KEYWORDS =
            Set.of("memoized", "unknown", "bitfield", "bit_field", "recordcase", "record_case");

    /** Hidden private constructor to prevent instantiation of utility class. */
    private AudioMetricsRepository() {}

    private static String generateCacheKey(
            String testName, String displayMode, String testHarness) {
        return testName + "_" + displayMode + "_" + testHarness;
    }

    private static String generateCacheKey(AudioTestInfo testInfo) {
        if (testInfo == null) {
            return DEFAULT_CACHE_KEY;
        }
        return generateCacheKey(
                testInfo.getTestName(),
                testInfo.getDisplayMode(),
                testInfo.getTestHarness().name());
    }

    private static String generateCacheKey(JSONObject infoJson) {
        if (infoJson == null) {
            return DEFAULT_CACHE_KEY;
        }
        return generateCacheKey(
                infoJson.optString(KEY_TEST_NAME, DEFAULT_UNKNOWN),
                infoJson.optString(KEY_DISPLAY_MODE, DEFAULT_UNFOLDED),
                infoJson.optString(KEY_TEST_HARNESS, DEFAULT_HARNESS));
    }

    /** Reads the active disk state into a local deduplication map. */
    private static Map<String, JSONObject> loadExistingMetrics(CtsVerifierReportLog reportLog) {
        Map<String, JSONObject> metricsMap = new HashMap<>();

        try {
            JSONObject existingStream = reportLog.getReportLogForStream();
            JSONArray existingMetrics =
                    existingStream != null
                            ? existingStream.optJSONArray(KEY_AUDIO_METRICS_RECORDS)
                            : null;
            if (existingMetrics != null) {
                for (int i = 0; i < existingMetrics.length(); i++) {
                    JSONObject metric = existingMetrics.getJSONObject(i);
                    JSONObject info = metric.optJSONObject(KEY_TEST_INFO);
                    if (info != null) {
                        String key = generateCacheKey(info);
                        metricsMap.put(key, metric);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "Failed to load existing metrics from disk", e);
        }
        return metricsMap;
    }

    /** Helper to convert snake_case proto field naming to PascalCase for reflection getters. */
    private static String toPascalCase(String snakeCase) {
        StringBuilder pascalCase = new StringBuilder();
        for (String word : snakeCase.split("_")) {
            if (!word.isEmpty()) {
                pascalCase
                        .append(word.substring(0, 1).toUpperCase(Locale.ROOT))
                        .append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return pascalCase.toString();
    }

    /** Helper to convert camelCase or PascalCase to snake_case. */
    private static String toSnakeCase(String camelCase) {
        if (camelCase == null) {
            return "";
        }
        return camelCase.replaceAll(REGEX_CAMEL, REPLACE_SNAKE)
                        .replaceAll(REGEX_DIGIT, REPLACE_SNAKE)
                        .toLowerCase(Locale.ROOT);
    }

    private static final class ProtoLiteAdapter implements JsonSerializer<MessageLite> {

        @Override
        public JsonElement serialize(
                MessageLite src, Type typeOfSrc, JsonSerializationContext context) {
            JsonObject json = new JsonObject();
            if (src == null) {
                return json;
            }
            try {
                for (Field field : src.getClass().getDeclaredFields()) {
                    String fieldName = field.getName();
                    if (!fieldName.endsWith(SUFFIX_PROTO_FIELD)
                            || fieldName.endsWith(SUFFIX_PROTO_CASE)) {
                        continue;
                    }

                    String baseName = fieldName.substring(0, fieldName.length() - 1);
                    String propName =
                            baseName.substring(0, 1).toUpperCase(Locale.ROOT) + baseName.substring(1);

                    if (trySerializeOneofField(src, propName, json, context)) {
                        continue;
                    }

                    serializeStandardField(src, propName, baseName, json, context);
                }
            } catch (Exception e) {
                Log.e(TAG, "Failed to serialize MessageLite", e);
            }
            return json;
        }

        private boolean trySerializeOneofField(
                MessageLite src,
                String propName,
                JsonObject json,
                JsonSerializationContext context) {
            try {
                Method caseMethod = src.getClass().getMethod(PREFIX_GET + propName + SUFFIX_CASE);
                Enum<?> oneofCase = (Enum<?>) caseMethod.invoke(src);
                String caseName = oneofCase.name();

                if (!caseName.contains(KEYWORD_NOT_SET)) {
                    Method getMethod =
                            src.getClass().getMethod(PREFIX_GET + toPascalCase(caseName));
                    Object val = getMethod.invoke(src);
                    if (val != null) {
                        json.add(caseName.toLowerCase(Locale.ROOT), context.serialize(val));
                    }
                }
                return true;
            } catch (NoSuchMethodException e) {
                return false; // Not a oneof field
            } catch (Exception e) {
                Log.e(TAG, "Failed to unwrap oneof field: " + propName, e);
                return true;
            }
        }

        private void serializeStandardField(
                MessageLite src,
                String propName,
                String baseName,
                JsonObject json,
                JsonSerializationContext context) {
            try {
                String key = toSnakeCase(baseName);

                // 1. Check if it's a repeated field (has get[PropName]List method)
                try {
                    Method getListMethod =
                            src.getClass().getMethod(PREFIX_GET + propName + SUFFIX_LIST);
                    Object val = getListMethod.invoke(src);
                    if (val != null) {
                        json.add(key, context.serialize(val));
                    }
                    return; // Successfully serialized repeated field
                } catch (NoSuchMethodException e) {
                    // Not a repeated field, proceed to singular field check
                }

                // 2. Check singular field hasMethod if applicable
                try {
                    Method hasMethod = src.getClass().getMethod(PREFIX_HAS + propName);
                    if (!(Boolean) hasMethod.invoke(src)) {
                        return;
                    }
                } catch (NoSuchMethodException e) {
                    // Required field or enum without hasMethod, proceed
                }

                // 3. Get singular field value
                Method getMethod = src.getClass().getMethod(PREFIX_GET + propName);
                Object val = getMethod.invoke(src);
                if (val != null) {
                    if (val instanceof Enum) {
                        json.addProperty(key, ((Enum<?>) val).name());
                    } else {
                        json.add(key, context.serialize(val));
                    }
                }
            } catch (NoSuchMethodException e) {
                // Getter not found
            } catch (Exception e) {
                Log.e(TAG, "Failed to serialize field: " + propName, e);
            }
        }
    }

    private static final Gson sGson =
            new GsonBuilder()
                    .setExclusionStrategies(
                            new ExclusionStrategy() {
                                @Override
                                public boolean shouldSkipField(FieldAttributes f) {
                                    String name = f.getName().toLowerCase(Locale.ROOT);
                                    return EXCLUDED_FIELD_KEYWORDS.stream().anyMatch(name::contains)
                                            || name.endsWith(SUFFIX_GSON_CASE)
                                            || name.endsWith(SUFFIX_GSON_CASE_UNDERSCORE);
                                }

                                @Override
                                public boolean shouldSkipClass(Class<?> clazz) {
                                    return false;
                                }
                            })
                    .setFieldNamingStrategy(
                            new FieldNamingStrategy() {
                                @Override
                                public String translateName(Field f) {
                                    String name = f.getName();
                                    if (name.endsWith(SUFFIX_PROTO_FIELD)) {
                                        name = name.substring(0, name.length() - 1);
                                    }
                                    return toSnakeCase(name);
                                }
                            })
                    .registerTypeHierarchyAdapter(MessageLite.class, new ProtoLiteAdapter())
                    .create();

    static JSONObject protoToJsonObject(AudioMetricsRecord recordProto) throws Exception {
        if (recordProto == null) {
            return new JSONObject();
        }
        return new JSONObject(sGson.toJson(recordProto));
    }

    /** Merges multiple TestInfo results into the repository and commits the updated array once. */
    public static synchronized void submit(
            @NonNull CtsVerifierReportLog reportLog, @NonNull List<AudioMetricsRecord> records) {
        Objects.requireNonNull(reportLog, "reportLog must not be null");
        Objects.requireNonNull(records, "records must not be null");
        if (records.isEmpty()) {
            return;
        }

        Map<String, JSONObject> metricsMap = loadExistingMetrics(reportLog);

        try {
            for (AudioMetricsRecord recordProto : records) {
                if (recordProto != null && recordProto.hasTestInfo()) {
                    AudioTestInfo testInfo = recordProto.getTestInfo();
                    try {
                        JSONObject currentMetric = protoToJsonObject(recordProto);

                        String key = generateCacheKey(testInfo);
                        metricsMap.put(key, currentMetric);
                    } catch (Exception e) {
                        String name = testInfo.getTestName();
                        Log.e(TAG, "Failed to serialize AudioMetricsRecord for test: " + name, e);
                    }
                }
            }

            JSONArray updatedArray = new JSONArray();
            for (JSONObject m : metricsMap.values()) {
                updatedArray.put(m);
            }

            reportLog.addValues(KEY_AUDIO_METRICS_RECORDS, updatedArray);
            reportLog.submit();
        } catch (Exception e) {
            Log.e(TAG, "Failed to serialize and submit metrics compiler array batch", e);
        }
    }

    /** Merges a new TestInfo result into the repository and commits the updated array. */
    public static synchronized void submit(
            @NonNull CtsVerifierReportLog reportLog, @NonNull AudioMetricsRecord recordProto) {
        Objects.requireNonNull(reportLog, "reportLog must not be null");
        Objects.requireNonNull(recordProto, "recordProto must not be null");
        submit(reportLog, List.of(recordProto));
    }
}

/*
 * Copyright (C) 2023 The Android Open Source Project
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
// @exportToGMSCore:skipFile()
package android.app.appsearch.testutil;

import android.annotation.NonNull;
import android.app.appsearch.Features;
import android.os.Build;
import android.os.SystemProperties;

import com.android.appsearch.flags.Flags;

/**
 * An implementation of {@link Features}. It returns true for most of the features, as all features
 * should be ready in the AppSearch platform backend. However, some features are disabled manually
 * because we have chosen to only land them after a specific Android version.
 * @hide
 */
public class MainlineFeaturesImpl implements Features {

    @Override
    public boolean isFeatureSupported(@NonNull String feature) {
        switch (feature) {
            // Features supported on all devices to which we ship. Note that this isn't a list of
            // what device versions the features were first added on -- it's a list of what device
            // versions the feature is supported and functional on if that device has a fully
            // updated AppSearch mainline module version.
            case Features.ADD_PERMISSIONS_AND_GET_VISIBILITY:
                // fall through
            case Features.GLOBAL_SEARCH_SESSION_GET_SCHEMA:
                // fall through
            case Features.GLOBAL_SEARCH_SESSION_GET_BY_ID:
                // fall through
            case Features.GLOBAL_SEARCH_SESSION_REGISTER_OBSERVER_CALLBACK:
                // fall through
            case Features.SEARCH_RESULT_MATCH_INFO_SUBMATCH:
                // fall through
            case Features.JOIN_SPEC_AND_QUALIFIED_ID:
                // fall through
            case Features.LIST_FILTER_QUERY_LANGUAGE:
                // fall through
            case Features.NUMERIC_SEARCH:
                // fall through
            case Features.SEARCH_SPEC_ADVANCED_RANKING_EXPRESSION:
                // fall through
            case Features.SEARCH_SPEC_PROPERTY_WEIGHTS:
                // fall through
            case Features.SEARCH_SUGGESTION:
                // fall through
            case Features.TOKENIZER_TYPE_RFC822:
                // fall through
            case Features.VERBATIM_SEARCH:
                // fall through
            case Features.SEARCH_SPEC_GROUPING_TYPE_PER_SCHEMA:
                // fall through
            case Features.SCHEMA_ADD_INDEXABLE_NESTED_PROPERTIES:
            // fall through
            case Features.SCHEMA_GET_INDEXABLE_NESTED_PROPERTIES:
            // fall through
            case Features.SCHEMA_SET_DESCRIPTION:
                // fall through
            case Features.SEARCH_SPEC_ADD_FILTER_PROPERTIES:
                // fall through
            case Features.LIST_FILTER_HAS_PROPERTY_FUNCTION:
                // fall through
            case Features.LIST_FILTER_MATCH_SCORE_EXPRESSION_FUNCTION:
                // fall through
            case Features.SEARCH_SPEC_SET_SEARCH_SOURCE_LOG_TAG:
                // fall through
            case Features.SET_SCHEMA_REQUEST_SET_PUBLICLY_VISIBLE:
                // fall through
            case Features.SET_SCHEMA_REQUEST_ADD_SCHEMA_TYPE_VISIBLE_TO_CONFIG:
                // fall through
            case Features.SCHEMA_EMBEDDING_QUANTIZATION:
                // fall through
            case Features.SEARCH_SPEC_SEARCH_STRING_PARAMETERS:
                // fall through
            case Features.SEARCH_SPEC_ADD_INFORMATIONAL_RANKING_EXPRESSIONS:
                // fall through
            case Features.SEARCH_SPEC_ADD_FILTER_DOCUMENT_IDS:
                // fall through
            case Features.SCHEMA_SCORABLE_PROPERTY_CONFIG:
                // fall through
            case Features.SEARCH_RESULT_PARENT_TYPES:
                // fall through
            case Features.SCHEMA_STRING_PROPERTY_CONFIG_DELETE_PROPAGATION_TYPE_PROPAGATE_FROM:
                // fall through
            case Features.SCHEMA_BLOB_HANDLE:
                // fall through
            case Features.SEARCH_SPEC_RANKING_FUNCTION_FILTER_BY_RANGE:
                // fall through
            case Features.SEARCH_SPEC_RANKING_FUNCTION_MAX_MIN_OR_DEFAULT:
                // fall through
            case Features.SEARCH_EMBEDDING_MATCH_INFO:
            // fall through
            case Features.SET_SCHEMA_REQUEST_SCHEMA_TYPE_DISPLAYED_BY_SYSTEM:
            // fall through
            case Features.SET_SCHEMA_REQUEST_SET_WIPEOUT_ACCOUNT:
                return true;

            // Features which are supported on T+ devices only.
            case Features.ENTERPRISE_GLOBAL_SEARCH_SESSION:
                return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU;

            // Features which are supported on U+ devices only.
            case Features.SET_SCHEMA_CIRCULAR_REFERENCES:
                // fall through
            case Features.SCHEMA_ADD_PARENT_TYPE:
                return Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE;

            // Features which are supported on Baklava+ devices only.
            case Features.SCHEMA_EMBEDDING_PROPERTY_CONFIG:
                // fall through
            case Features.SCHEMA_EMBEDDING_APPROXIMATE_NEAREST_NEIGHBOR:
                // fall through
            case Features.SCHEMA_EMBEDDING_PRE_QUANTIZED_DATA:
                return isAtLeastBaklava();
            case Features.ISOLATED_STORAGE:
                return Flags.enableIsolatedStorage()
                        && SystemProperties.getBoolean(
                                "ro.appsearch.feature.enable_isolated_storage", /* def= */ false)
                        && (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE);

            // Features which are supported on Cinnamon Bun+ devices only.
            case Features.SCHEMA_JOINABLE_REPEATED_PROPERTIES:
                // Currently, this feature is rollback incompatible to older AppSearch versions.
                // Therefore, restrict this feature on C+ only.
                // - AppSearch propagates this boolean value (with C+ SDK_INT check) to Icing in
                //   IcingOptionsConfig.
                // - Icing rejects a schema with repeated joinable fields if the feature is not
                //   enabled. This ensures rollback compatibility.
                //
                // TODO(b/457496944): change Icing backup schema to cover repeated joinable fields
                //   and modify SDK_INT check here if we decide to support this feature on T.
                return Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN;
        }
        throw new IllegalArgumentException("Unhandled Features string: " + feature);
    }

    @Override
    public int getMaxIndexedProperties() {
        return 64;
    }

     private static boolean isAtLeastBaklava() {
        return Build.VERSION.SDK_INT >= 36
                || (Build.VERSION.SDK_INT == 35 && Build.VERSION.CODENAME.equals("Baklava"));
    }
}

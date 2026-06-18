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
package com.android.cts.pcc.service.nonpccclient;

import android.app.Service;
import android.app.blob.BlobStoreManager;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;

import com.android.cts.pcc.service.common.BlobStoreTestUtils;
import com.android.cts.pcc.service.common.IBlobStoreTestController;

public class BlobStoreNonPccControlService extends Service {
    private static final String TAG = "BlobStoreNonPccControlService";

    private BlobStoreManager mBlobStoreManager;

    private final IBlobStoreTestController.Stub mBinder =
            new IBlobStoreTestController.Stub() {
                @Override
                public void commitBlob(String testSuffix) {
                    try {
                        BlobStoreTestUtils.commitBlob(mBlobStoreManager, testSuffix);
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to commit blob", e);
                        throw new RuntimeException(e);
                    }
                }

                @Override
                public boolean tryReadBlob(String testSuffix) {
                    try {
                        return BlobStoreTestUtils.tryReadBlob(mBlobStoreManager, testSuffix);
                    } catch (Exception e) {
                        Log.e(TAG, "Failed to read blob", e);
                        throw new RuntimeException(e);
                    }
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        mBlobStoreManager = getSystemService(BlobStoreManager.class);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return mBinder;
    }
}

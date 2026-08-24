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

package android.security.cts.cve_2026_58930;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import java.util.Locale;

public class SquattingProvider extends ContentProvider {
  public static volatile boolean sAccessed = false;

  @Override
  public boolean onCreate() {
    return true;
  }

  private void checkAccess() {
    int callingUid = Binder.getCallingUid();

    // Ignore access from our own test app
    if (callingUid == Process.myUid()) {
      return;
    }

    // If calling UID is SYSTEM_UID, it's a privileged component accessing the squatted provider.
    if (callingUid == Process.SYSTEM_UID) {
      sAccessed = true;
      return;
    }

    // Also check if the caller is SystemUI by inspecting package names
    String[] packages = getContext().getPackageManager().getPackagesForUid(callingUid);
    if (packages != null) {
      for (String pkg : packages) {
        if (pkg != null && pkg.toLowerCase(Locale.ROOT).contains("systemui")) {
          sAccessed = true;
          return;
        }
      }
    }
  }

  @Override
  public Bundle call(String method, String arg, Bundle extras) {
    checkAccess();
    return new Bundle();
  }

  @Override
  public Cursor query(
      Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
    checkAccess();
    return null;
  }

  @Override
  public String getType(Uri uri) {
    return null;
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    return null;
  }

  @Override
  public int delete(Uri uri, String selection, String[] selectionArgs) {
    return 0;
  }

  @Override
  public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
    return 0;
  }
}

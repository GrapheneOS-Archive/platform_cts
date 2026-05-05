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

package android.app.people.cts;

import static com.google.common.truth.Truth.assertThat;
import static org.junit.Assert.assertThrows;

import android.app.people.EntityId;
import android.app.people.flags.Flags;
import android.content.pm.ShareTargetId;
import android.content.pm.ShortcutId;
import android.content.pm.UserPackage;
import android.os.Parcel;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class EntityIdTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    public void testEntityId_contactId() throws Exception {
        long contactId = 123L;
        EntityId id = EntityId.contactId(contactId);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_CONTACT_ID);
        assertThat(id.getContactId()).isEqualTo(contactId);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_name_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.name(null));
    }

    @Test
    public void testEntityId_name() throws Exception {
        String name = "name";
        EntityId id = EntityId.name(name);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_NAME);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isEqualTo(name);
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_emailAddress_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.emailAddress(null));
    }

    @Test
    public void testEntityId_emailAddress() throws Exception {
        String emailAddress = "email@address.com";
        EntityId id = EntityId.emailAddress(emailAddress);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_EMAIL_ADDRESS);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isEqualTo(emailAddress);
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_phoneNumber_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.phoneNumber(null));
    }

    @Test
    public void testEntityId_phoneNumber() throws Exception {
        String phoneNumber = "1234567890";
        EntityId id = EntityId.phoneNumber(phoneNumber);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_PHONE_NUMBER);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isEqualTo(phoneNumber);
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_shortcutId_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.shortcutId(null));
    }

    @Test
    public void testEntityId_shortcutId() throws Exception {
        UserPackage userPackage = UserPackage.of(1, "com.example.app");
        ShortcutId shortcutId = new ShortcutId(userPackage, "shortcut");
        EntityId id = EntityId.shortcutId(shortcutId);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_SHORTCUT_ID);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isEqualTo(shortcutId);
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_shareTargetId_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.shareTargetId(null));
    }

    @Test
    public void testEntityId_shareTargetId() throws Exception {
        UserPackage userPackage = UserPackage.of(1, "com.example.app");
        String className = "com.example.app.Class";
        ShareTargetId shareTargetId = new ShareTargetId(userPackage, className, "shareTarget");
        EntityId id = EntityId.shareTargetId(shareTargetId);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_SHARE_TARGET_ID);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isEqualTo(shareTargetId);
        assertThat(id.getUserPackage()).isNull();
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_userPackage_checkNotNull() {
        assertThrows(NullPointerException.class, () -> EntityId.userPackage(null));
    }

    @Test
    public void testEntityId_userPackage() throws Exception {
        UserPackage userPackage = UserPackage.of(1, "com.example.app");
        EntityId id = EntityId.userPackage(userPackage);

        Parcel parcel = Parcel.obtain();
        id.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        EntityId parcelled = EntityId.CREATOR.createFromParcel(parcel);

        assertThat(id.getType()).isEqualTo(EntityId.TYPE_USER_PACKAGE);
        assertThat(id.getContactId()).isEqualTo(-1);
        assertThat(id.getName()).isNull();
        assertThat(id.getEmailAddress()).isNull();
        assertThat(id.getPhoneNumber()).isNull();
        assertThat(id.getShortcutId()).isNull();
        assertThat(id.getShareTargetId()).isNull();
        assertThat(id.getUserPackage()).isEqualTo(userPackage);
        assertThat(parcelled).isNotSameInstanceAs(id);
        assertThat(parcelled).isEqualTo(id);
    }

    @Test
    public void testEntityId_invalidParcel() throws Exception {
        String name = null;
        Parcel parcel = Parcel.obtain();
        parcel.writeInt(EntityId.TYPE_NAME);
        parcel.writeString(name);
        parcel.setDataPosition(0);
        assertThrows(NullPointerException.class, () -> EntityId.CREATOR.createFromParcel(parcel));
    }
}

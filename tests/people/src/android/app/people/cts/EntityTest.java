/**
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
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

import android.app.people.Entity;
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
import java.util.Arrays;
import java.util.List;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@SmallTest
@RequiresFlagsEnabled(Flags.FLAG_ENABLE_PWM_SERVICE)
@RunWith(AndroidJUnit4.class)
public class EntityTest {

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private static final double EPSILON = 1e-6;

    @Test
    public void testEntityBuilder_nullId() {
        assertThrows(NullPointerException.class, () -> new Entity.Builder(null));
    }

    @Test
    public void testEntityBuilder_nullLabels() {
        assertThrows(
                NullPointerException.class,
                () -> new Entity.Builder(EntityId.contactId(123L)).setLabels(null));
    }

    @Test
    public void testEntity_invalidParcel() throws Exception {
        EntityId id = null;
        double score = 0.0;
        List<String> labels = Arrays.asList();
        Parcel parcel = Parcel.obtain();
        parcel.writeTypedObject(id, 0);
        parcel.writeDouble(score);
        parcel.writeList(labels);
        parcel.setDataPosition(0);
        assertThrows(NullPointerException.class, () -> Entity.CREATOR.createFromParcel(parcel));
    }

    @Test
    public void testEntity_contactId() throws Exception {
        long contactId = 123L;
        EntityId id = EntityId.contactId(contactId);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_CONTACT_ID);
        assertThat(entity.getId().getContactId()).isEqualTo(contactId);
        assertThat(entity.getScore()).isWithin(EPSILON).of(Double.MIN_VALUE);
        assertThat(entity.getLabels()).isEmpty();
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_CONTACT_ID);
        assertThat(parcelled.getId().getContactId()).isEqualTo(contactId);
        assertThat(parcelled.getScore()).isWithin(EPSILON).of(Double.MIN_VALUE);
        assertThat(parcelled.getLabels()).isEmpty();
    }

    @Test
    public void testEntity_name() throws Exception {
        String name = "name";
        EntityId id = EntityId.name(name);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_NAME);
        assertThat(entity.getId().getName()).isEqualTo(name);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_NAME);
        assertThat(parcelled.getId().getName()).isEqualTo(name);
    }

    @Test
    public void testEntity_emailAddress() throws Exception {
        String emailAddress = "emailAddress";
        EntityId id = EntityId.emailAddress(emailAddress);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_EMAIL_ADDRESS);
        assertThat(entity.getId().getEmailAddress()).isEqualTo(emailAddress);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_EMAIL_ADDRESS);
        assertThat(parcelled.getId().getEmailAddress()).isEqualTo(emailAddress);
    }

    @Test
    public void testEntity_phoneNumber() throws Exception {
        String phoneNumber = "phoneNumber";
        EntityId id = EntityId.phoneNumber(phoneNumber);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_PHONE_NUMBER);
        assertThat(entity.getId().getPhoneNumber()).isEqualTo(phoneNumber);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_PHONE_NUMBER);
        assertThat(parcelled.getId().getPhoneNumber()).isEqualTo(phoneNumber);
    }

    @Test
    public void testEntity_shortcutId() throws Exception {
        UserPackage userPackage = UserPackage.of(0, "packageName");
        ShortcutId shortcutId = new ShortcutId(userPackage, "id");
        EntityId id = EntityId.shortcutId(shortcutId);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_SHORTCUT_ID);
        assertThat(entity.getId().getShortcutId()).isEqualTo(shortcutId);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_SHORTCUT_ID);
        assertThat(parcelled.getId().getShortcutId()).isEqualTo(shortcutId);
    }

    @Test
    public void testEntity_shareTargetId() throws Exception {
        UserPackage userPackage = UserPackage.of(0, "packageName");
        ShareTargetId shareTargetId = new ShareTargetId(userPackage, "className", "id");
        EntityId id = EntityId.shareTargetId(shareTargetId);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_SHARE_TARGET_ID);
        assertThat(entity.getId().getShareTargetId()).isEqualTo(shareTargetId);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_SHARE_TARGET_ID);
        assertThat(parcelled.getId().getShareTargetId()).isEqualTo(shareTargetId);
    }

    @Test
    public void testEntity_userPackage() throws Exception {
        int userId = 0;
        String packageName = "packageName";
        UserPackage userPackage = UserPackage.of(userId, packageName);
        EntityId id = EntityId.userPackage(userPackage);

        Entity entity = new Entity.Builder(id).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_USER_PACKAGE);
        assertThat(entity.getId().getUserPackage()).isEqualTo(userPackage);
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_USER_PACKAGE);
        assertThat(parcelled.getId().getUserPackage()).isEqualTo(userPackage);
    }

    @Test
    public void testEntity_full() throws Exception {
        long contactId = 123L;
        double score = 0.31415926;
        List<String> labels = Arrays.asList("HIGH", "LOW", "MEDIUM");
        EntityId id = EntityId.contactId(contactId);

        Entity entity = new Entity.Builder(id).setScore(score).setLabels(labels).build();
        Parcel parcel = Parcel.obtain();
        entity.writeToParcel(parcel, 0);
        parcel.setDataPosition(0);
        Entity parcelled = Entity.CREATOR.createFromParcel(parcel);

        assertThat(entity.getId().getType()).isEqualTo(EntityId.TYPE_CONTACT_ID);
        assertThat(entity.getId().getContactId()).isEqualTo(contactId);
        assertThat(entity.getScore()).isWithin(EPSILON).of(score);
        assertThat(entity.getLabels()).containsExactlyElementsIn(labels).inOrder();
        assertThat(parcelled.getId().getType()).isEqualTo(EntityId.TYPE_CONTACT_ID);
        assertThat(parcelled.getId().getContactId()).isEqualTo(contactId);
        assertThat(parcelled.getScore()).isWithin(EPSILON).of(score);
        assertThat(parcelled.getLabels()).containsExactlyElementsIn(labels).inOrder();
    }
}

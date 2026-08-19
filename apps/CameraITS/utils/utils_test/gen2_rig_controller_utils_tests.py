# Copyright 2026 The Android Open Source Project
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#      http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
"""Tests for gen2_rig_controller_utils."""

import os
import unittest

import cv2
import gen2_rig_controller_utils
import image_processing_utils
import numpy as np

_QR_CODE_FILE = 'qr_code.png'
_ANGLE_TOLERANCE = 1.0  # degrees
_MAX_8BIT_VALUE = 255


class Gen2RigControllerUtilsTest(unittest.TestCase):
  """Unit tests for gen2_rig_controller_utils module."""

  def setUp(self):
    super().setUp()
    qr_path = os.path.join(
        image_processing_utils.TEST_IMG_DIR, _QR_CODE_FILE
    )
    self.qr_img_bgr = cv2.imread(qr_path)

  def _rotate_and_wrap_bgra(self, angle_deg):
    """Helper to rotate QR code and wrap in BGRA format."""
    h, w = self.qr_img_bgr.shape[:2]
    pad = max(w, h)
    padded = cv2.copyMakeBorder(
        self.qr_img_bgr, pad, pad, pad, pad,
        cv2.BORDER_CONSTANT,
        value=[_MAX_8BIT_VALUE, _MAX_8BIT_VALUE, _MAX_8BIT_VALUE]
    )
    p_h, p_w = padded.shape[:2]
    center = (p_w // 2, p_h // 2)
    rot_matrix = cv2.getRotationMatrix2D(center, -angle_deg, 1.0)
    rotated_bgr = cv2.warpAffine(
        padded, rot_matrix, (p_w, p_h),
        borderValue=(_MAX_8BIT_VALUE, _MAX_8BIT_VALUE, _MAX_8BIT_VALUE)
    )
    return cv2.cvtColor(rotated_bgr, cv2.COLOR_BGR2BGRA)

  def test_get_angle_upright_qr_code_returns_zero(self):
    """Verifies that an upright (0 deg) QR code returns 0 degree angle."""
    bgra_qr = cv2.cvtColor(self.qr_img_bgr, cv2.COLOR_BGR2BGRA)

    corr_angle = gen2_rig_controller_utils._get_angle_from_qr_code(bgra_qr)

    self.assertAlmostEqual(corr_angle, 0.0, delta=_ANGLE_TOLERANCE)

  def test_get_angle_rotated_90_clockwise_returns_negative_90(self):
    """Verifies that a 90 deg CW rotated QR code returns -90 deg correction."""
    rotated_bgr = cv2.rotate(self.qr_img_bgr, cv2.ROTATE_90_CLOCKWISE)
    bgra_qr = cv2.cvtColor(rotated_bgr, cv2.COLOR_BGR2BGRA)

    corr_angle = gen2_rig_controller_utils._get_angle_from_qr_code(bgra_qr)

    self.assertAlmostEqual(corr_angle, -90.0, delta=_ANGLE_TOLERANCE)

  def test_get_angle_rotated_180_returns_180(self):
    """Verifies that a 180 deg rotated QR code returns 180 deg correction."""
    rotated_bgr = cv2.rotate(self.qr_img_bgr, cv2.ROTATE_180)
    bgra_qr = cv2.cvtColor(rotated_bgr, cv2.COLOR_BGR2BGRA)

    corr_angle = gen2_rig_controller_utils._get_angle_from_qr_code(bgra_qr)

    self.assertAlmostEqual(abs(corr_angle), 180.0, delta=_ANGLE_TOLERANCE)

  def test_get_angle_rotated_270_clockwise_returns_90(self):
    """Verifies that a 270 deg CW rotated QR code returns +90 deg correction."""
    rotated_bgr = cv2.rotate(self.qr_img_bgr, cv2.ROTATE_90_COUNTERCLOCKWISE)
    bgra_qr = cv2.cvtColor(rotated_bgr, cv2.COLOR_BGR2BGRA)

    corr_angle = gen2_rig_controller_utils._get_angle_from_qr_code(bgra_qr)

    self.assertAlmostEqual(corr_angle, 90.0, delta=_ANGLE_TOLERANCE)

  def test_get_angle_rotated_45_clockwise_returns_negative_45(self):
    """Verifies that a 45 deg CW rotated QR code returns -45 deg correction."""
    bgra_qr = self._rotate_and_wrap_bgra(45)

    corr_angle = gen2_rig_controller_utils._get_angle_from_qr_code(bgra_qr)

    self.assertAlmostEqual(corr_angle, -45.0, delta=_ANGLE_TOLERANCE)

  def test_get_angle_empty_image_raises_value_error(self):
    """Verifies ValueError is raised if image has no non-zero alpha pixels."""
    empty_bgra = np.zeros((100, 100, 4), dtype=np.uint8)

    with self.assertRaises(ValueError):
      gen2_rig_controller_utils._get_angle_from_qr_code(empty_bgra)

  def test_check_channel_valid_channel_zero_succeeds(self):
    """Verifies channel 0 is accepted as valid."""
    gen2_rig_controller_utils._check_channel(0)

  def test_check_channel_valid_max_channel_succeeds(self):
    """Verifies maximum valid channel ID is accepted."""
    gen2_rig_controller_utils._check_channel(
        gen2_rig_controller_utils._MAX_CHANNEL_ID
    )

  def test_check_channel_exceeding_max_raises_value_error(self):
    """Verifies invalid channel ID above maximum raises ValueError."""
    invalid_channel = gen2_rig_controller_utils._MAX_CHANNEL_ID + 1

    with self.assertRaises(ValueError):
      gen2_rig_controller_utils._check_channel(invalid_channel)


if __name__ == '__main__':
  unittest.main()

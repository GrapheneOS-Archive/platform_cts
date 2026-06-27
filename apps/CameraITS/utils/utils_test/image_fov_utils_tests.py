# Copyright 2023 The Android Open Source Project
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
"""Tests for image_fov_utils."""

import math
import unittest

import image_fov_utils
import its_session_utils


class ImageFovUtilsTest(unittest.TestCase):
  """Unit tests for this module."""

  def test_calc_expected_circle_image_ratio(self):
    """Unit test for calc_expected_circle_image_ratio.

    Test by using 5% area circle in VGA cropped to nHD format
    """
    ref_fov = {'w': 640, 'h': 480, 'percent': 5}
    # nHD format cut down
    img_w, img_h = 640, 360
    nhd = image_fov_utils.calc_expected_circle_image_ratio(
        ref_fov, img_w, img_h)
    self.assertTrue(math.isclose(nhd, 5*480/360, abs_tol=0.01))

  def test_check_ar(self):
    """Unit test for aspect ratio check."""
    # Circle true
    circle = {'w': 1, 'h': 1}
    ar_gt = 1.0
    w, h = 640, 480
    e_msg_stem = 'check_ar_true'
    e_msg = image_fov_utils.check_ar(circle, ar_gt, w, h, e_msg_stem)
    self.assertIsNone(e_msg)

    # Circle false
    circle = {'w': 2, 'h': 1}
    e_msg_stem = 'check_ar_false'
    e_msg = image_fov_utils.check_ar(circle, ar_gt, w, h, e_msg_stem)
    self.assertIn('check_ar_false', e_msg)

  def test_check_crop(self):
    """Unit test for crop check."""
    # Crop true
    circle = {'w': 100, 'h': 100, 'x_offset': 1, 'y_offset': 1}
    cc_gt = {'hori': 1.0, 'vert': 1.0}
    w, h = 640, 480
    e_msg_stem = 'check_crop_true'
    crop_thresh_factor = 1
    e_msg = image_fov_utils.check_crop(circle, cc_gt, w, h,
                                       e_msg_stem, crop_thresh_factor)
    self.assertIsNone(e_msg)

    # Crop false
    circle = {'w': 100, 'h': 100, 'x_offset': 2, 'y_offset': 1}
    e_msg_stem = 'check_crop_false'
    e_msg = image_fov_utils.check_crop(circle, cc_gt, w, h,
                                       e_msg_stem, crop_thresh_factor)
    self.assertIn('check_crop_false', e_msg)

  def test_check_ar_with_marginal_pass(self):
    """Unit test for aspect ratio check with marginal pass."""
    circle = {'w': 1, 'h': 1}
    ar_gt = 1.0
    w, h = 640, 480
    e_msg_stem = 'check_ar_marginal'
    # PASS case
    status, msg = image_fov_utils.check_ar_with_marginal_pass(
        circle, ar_gt, w, h, e_msg_stem)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)
    self.assertIsNone(msg)

    # MARGINAL case (thresh_ar for 640x480 is ~0.0574. Diff between 0.0517 and 0.0574 is marginal)
    circle_marginal = {'w': 1.053, 'h': 1.0}
    status, msg = image_fov_utils.check_ar_with_marginal_pass(
        circle_marginal, ar_gt, w, h, e_msg_stem)
    self.assertEqual(status, its_session_utils.TestPassingStatus.MARGINAL)
    self.assertIn('marginal', msg)

    # FAIL case
    circle_fail = {'w': 2, 'h': 1}
    status, msg = image_fov_utils.check_ar_with_marginal_pass(
        circle_fail, ar_gt, w, h, e_msg_stem)
    self.assertEqual(status, its_session_utils.TestPassingStatus.FAIL)
    self.assertIn('check_ar_marginal', msg)

  def test_check_crop_with_marginal_pass(self):
    """Unit test for crop check with marginal pass."""
    circle = {'w': 100, 'h': 100, 'x_offset': 1, 'y_offset': 1}
    cc_gt = {'hori': 1.0, 'vert': 1.0}
    w, h = 640, 480
    e_msg_stem = 'check_crop_marginal'
    crop_thresh_factor = 1
    # PASS case
    status, msg = image_fov_utils.check_crop_with_marginal_pass(
        circle, cc_gt, w, h, e_msg_stem, crop_thresh_factor)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)
    self.assertIsNone(msg)

    # FAIL case
    circle_fail = {'w': 100, 'h': 100, 'x_offset': 2, 'y_offset': 1}
    status, msg = image_fov_utils.check_crop_with_marginal_pass(
        circle_fail, cc_gt, w, h, e_msg_stem, crop_thresh_factor)
    self.assertEqual(status, its_session_utils.TestPassingStatus.FAIL)
    self.assertIn('check_crop_marginal', msg)

  def test_check_fov_with_marginal_pass(self):
    """Unit test for FoV check with marginal pass."""
    w, h = 640, 480
    ref_fov = {'w': 640, 'h': 480, 'percent': 10.0}
    # For 10% fov in 640x480, r = sqrt(10 * 307200 / (100 * pi)) ~ 98.88
    r_pass = math.sqrt(10.0 * w * h / (100 * math.pi))
    circle_pass = {'r': r_pass}
    status, msg = image_fov_utils.check_fov_with_marginal_pass(
        circle_pass, ref_fov, w, h)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)
    self.assertIsNone(msg)

    # MARGINAL case (TOL for 11.6 is 0.15 * 11.6 = 1.74. Marginal threshold is 1.74 * 0.9 = 1.566. Diff is 1.6)
    r_marginal = math.sqrt(11.6 * w * h / (100 * math.pi))
    circle_marginal = {'r': r_marginal}
    status, msg = image_fov_utils.check_fov_with_marginal_pass(
        circle_marginal, ref_fov, w, h)
    self.assertEqual(status, its_session_utils.TestPassingStatus.MARGINAL)
    self.assertIn('marginal', msg)

    # FAIL case (diff > 1.5, e.g. fov ~12.0%)
    r_fail = math.sqrt(12.0 * w * h / (100 * math.pi))
    circle_fail = {'r': r_fail}
    status, msg = image_fov_utils.check_fov_with_marginal_pass(
        circle_fail, ref_fov, w, h)
    self.assertEqual(status, its_session_utils.TestPassingStatus.FAIL)
    self.assertIn('FoV', msg)

if __name__ == '__main__':
  unittest.main()


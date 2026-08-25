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
"""Tests for its_session_utils."""

import collections
import unittest
import unittest.mock

import numpy
import operator

import image_processing_utils
import its_session_utils


# intensity values of Y-plane array from ITS testing
_EMPIRICAL_TABLET_OFF_BRIGHTNESS = 0.11
_PLACEHOLDER_SCENE = 'its_session_utils_unittest_scene'
_TEST_IMG_W = 640
_TEST_IMG_H = 480


def _generate_test_image(brightness):
  """Creates a Y plane array with pixel values of brightness.

  Args:
    brightness: float between [0.0, 1.0]

  Returns:
    test_image: Y plane array with elements of value brightness.
  """
  test_image = numpy.zeros((_TEST_IMG_W, _TEST_IMG_H, 1), dtype=float)
  test_image.fill(brightness)
  return test_image


class ItsSessionUtilsTests(unittest.TestCase):
  """Run a suite of unit tests on this module."""

  def setUp(self):
    super().setUp()
    self.test_image_zero = _generate_test_image(0.0)
    self.test_image_half = _generate_test_image(0.5)
    self.test_image_one = _generate_test_image(1.0)
    self.addCleanup(unittest.mock.patch.stopall)
    unittest.mock.patch.object(
        image_processing_utils, 'write_image', autospec=True).start()

  def test_validate_lighting_state_on_at_zero(self):
    with self.assertRaises(AssertionError):
      its_session_utils.validate_lighting(
          self.test_image_zero, _PLACEHOLDER_SCENE)

  def test_validate_lighting_state_on_at_half(self):
    its_session_utils.validate_lighting(
        self.test_image_half, _PLACEHOLDER_SCENE)

  def test_validate_lighting_state_on_at_one(self):
    its_session_utils.validate_lighting(
        self.test_image_one, _PLACEHOLDER_SCENE)

  def test_validate_lighting_state_off_at_zero(self):
    its_session_utils.validate_lighting(
        self.test_image_zero, _PLACEHOLDER_SCENE, state='OFF')

  def test_validate_lighting_state_off_at_half(self):
    with self.assertRaises(AssertionError):
      its_session_utils.validate_lighting(
          self.test_image_half, _PLACEHOLDER_SCENE, state='OFF')

  def test_validate_lighting_state_off_at_one(self):
    with self.assertRaises(AssertionError):
      its_session_utils.validate_lighting(
          self.test_image_one, _PLACEHOLDER_SCENE, state='OFF')

  def test_validate_lighting_state_off_tablet_off_handles_noise(self):
    test_image_tablet_off = _generate_test_image(
        _EMPIRICAL_TABLET_OFF_BRIGHTNESS)
    its_session_utils.validate_lighting(test_image_tablet_off,
                                        _PLACEHOLDER_SCENE,
                                        state='OFF',
                                        tablet_state='OFF')

  def test_check_threshold_with_marginal_pass(self):
    threshold = 100
    marginal_factor = 0.1  # 10%
    context = 'Brightness'

    # Test PASS (operator.gt)
    status, msg = its_session_utils.check_threshold_with_marginal_pass(
        115, threshold, operator.gt, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)
    self.assertIsNone(msg)

    # Test MARGINAL (operator.gt) -> 100 * (1 + 0.1) = 110
    status, msg = its_session_utils.check_threshold_with_marginal_pass(
        105, threshold, operator.gt, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.MARGINAL)
    self.assertIn('MARGINAL', msg)

    # Test FAIL (operator.gt)
    status, msg = its_session_utils.check_threshold_with_marginal_pass(
        85, threshold, operator.gt, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.FAIL)
    self.assertIn('FAILED', msg)

    # Test PASS (operator.lt)
    status, msg = its_session_utils.check_threshold_with_marginal_pass(
        85, threshold, operator.lt, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)

    # Test MARGINAL (operator.lt) -> 100 * (1 - 0.1) = 90
    status, msg = its_session_utils.check_threshold_with_marginal_pass(
        95, threshold, operator.lt, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.MARGINAL)

  def test_check_close_threshold_with_marginal_pass(self):
    threshold = 10.0
    abs_tol = 1.0
    marginal_factor = 0.2  # 20% of tolerance
    context = 'Focus'
    # Marginal boundary: abs_tol * (1 - 0.2) = 0.8 diff

    # Test PASS (diff < 0.8)
    status, msg = its_session_utils.check_close_threshold_with_marginal_pass(
        10.5, threshold, abs_tol, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)

    # Test MARGINAL (diff between 0.8 and 1.0)
    status, msg = its_session_utils.check_close_threshold_with_marginal_pass(
        10.9, threshold, abs_tol, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.MARGINAL)
    self.assertIn('marginal', msg)

    # Test FAIL (diff > 1.0)
    status, msg = its_session_utils.check_close_threshold_with_marginal_pass(
        11.1, threshold, abs_tol, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.FAIL)
    self.assertIn('FAILED', msg)

    # Test PASS (negative diff)
    status, msg = its_session_utils.check_close_threshold_with_marginal_pass(
        9.3, threshold, abs_tol, marginal_factor, context)
    self.assertEqual(status, its_session_utils.TestPassingStatus.PASS)


  @unittest.mock.patch.object(
      its_session_utils.ItsSession, '__init__', return_value=None
  )
  def test_classify_camera_ids_virtual_cropped_front_camera(self, mock_init):
    session = its_session_utils.ItsSession()
    props_1 = {
        'android.lens.facing': 0,
        'android.sensor.info.physicalSize': {'width': 6.0, 'height': 4.5},
        'android.sensor.info.activeArraySize': {
            'left': 0, 'top': 0, 'right': 4000, 'bottom': 3000
        },
    }
    props_3 = {
        'android.lens.facing': 0,
        'android.sensor.info.physicalSize': {'width': 6.0, 'height': 4.5},
        'android.sensor.info.activeArraySize': {
            'left': 0, 'top': 0, 'right': 4000, 'bottom': 3000
        },
    }
    id_to_props = {'1': props_1, '3': props_3}
    facing_to_ids = {0: ['1', '3']}

    fov_facing = collections.namedtuple('FovAndFacing', ['fov', 'facing'])
    id_to_fov_facing = {
        '1': fov_facing('82.0', 0),
        '3': fov_facing('72.5', 0),
    }

    with unittest.mock.patch.object(
        session, '_camera_id_to_props', return_value=id_to_props
    ), unittest.mock.patch.object(
        session, 'get_facing_to_ids', return_value=facing_to_ids
    ), unittest.mock.patch.object(
        session, '_get_id_to_fov_facing', return_value=id_to_fov_facing
    ), unittest.mock.patch.object(
        session, 'get_primary_camera_id', return_value='1'
    ):
      classification = session.classify_camera_ids()
      self.assertEqual(classification.primary_ids, ['1'])
      self.assertEqual(classification.virtual_cropped_ids, ['3'])
      self.assertEqual(
          classification.details['3'].status,
          its_session_utils.CAMERA_TYPE_VIRTUAL_CROPPED,
      )
      self.assertEqual(classification.details['3'].parent_id, '1')
      self.assertEqual(classification.details['3'].facing, 0)
      self.assertEqual(classification.details['1'].status, 'primary')
      self.assertIsNone(classification.details['1'].parent_id)
      self.assertTrue(session.is_virtual_cropped_camera('3'))
      self.assertFalse(session.is_virtual_cropped_camera('1'))

  @unittest.mock.patch.object(
      its_session_utils.ItsSession, '__init__', return_value=None
  )
  def test_classify_camera_ids_cropped_front_camera_same_pitch_and_fl(
      self, mock_init
  ):
    session = its_session_utils.ItsSession()
    props_1 = {
        'android.lens.facing': 0,
        'android.lens.info.availableFocalLengths': [2.1, 2.7],
        'android.sensor.info.physicalSize': {
            'width': 4.08576, 'height': 3.06432
        },
        'android.sensor.info.pixelArraySize': {'width': 3648, 'height': 2736},
        'android.sensor.info.activeArraySize': {
            'left': 0, 'top': 0, 'right': 3648, 'bottom': 2736
        },
    }
    props_3 = {
        'android.lens.facing': 0,
        'android.lens.info.availableFocalLengths': [2.1, 2.7],
        'android.sensor.info.physicalSize': {
            'width': 3.11808, 'height': 2.32960
        },
        'android.sensor.info.pixelArraySize': {'width': 2784, 'height': 2080},
        'android.sensor.info.activeArraySize': {
            'left': 0, 'top': 0, 'right': 2784, 'bottom': 2080
        },
    }
    id_to_props = {'1': props_1, '3': props_3}
    facing_to_ids = {0: ['1', '3']}

    fov_facing = collections.namedtuple('FovAndFacing', ['fov', 'facing'])
    id_to_fov_facing = {
        '1': fov_facing('101.1', 0),
        '3': fov_facing('85.6', 0),
    }

    with unittest.mock.patch.object(
        session, '_camera_id_to_props', return_value=id_to_props
    ), unittest.mock.patch.object(
        session, 'get_facing_to_ids', return_value=facing_to_ids
    ), unittest.mock.patch.object(
        session, '_get_id_to_fov_facing', return_value=id_to_fov_facing
    ), unittest.mock.patch.object(
        session, 'get_primary_camera_id', return_value='1'
    ):
      classification = session.classify_camera_ids()
      self.assertEqual(classification.primary_ids, ['1'])
      self.assertEqual(classification.virtual_cropped_ids, ['3'])
      self.assertEqual(
          classification.details['3'].status,
          its_session_utils.CAMERA_TYPE_VIRTUAL_CROPPED,
      )
      self.assertEqual(classification.details['3'].parent_id, '1')
      self.assertEqual(classification.details['1'].status, 'primary')
      self.assertTrue(session.is_virtual_cropped_camera('3'))
      self.assertFalse(session.is_virtual_cropped_camera('1'))

  @unittest.mock.patch.object(
      its_session_utils.ItsSession, '__init__', return_value=None
  )
  def test_classify_camera_ids_independent_optical_sensor(self, mock_init):
    session = its_session_utils.ItsSession()
    props_0 = {
        'android.lens.facing': 1,
        'android.sensor.info.physicalSize': {'width': 8.0, 'height': 6.0},
    }
    props_2 = {
        'android.lens.facing': 1,
        'android.sensor.info.physicalSize': {'width': 5.0, 'height': 3.8},
    }
    id_to_props = {'0': props_0, '2': props_2}
    facing_to_ids = {1: ['0', '2']}

    fov_facing = collections.namedtuple('FovAndFacing', ['fov', 'facing'])
    id_to_fov_facing = {
        '0': fov_facing('85.3', 1),
        '2': fov_facing('116.3', 1),
    }

    with unittest.mock.patch.object(
        session, '_camera_id_to_props', return_value=id_to_props
    ), unittest.mock.patch.object(
        session, 'get_facing_to_ids', return_value=facing_to_ids
    ), unittest.mock.patch.object(
        session, '_get_id_to_fov_facing', return_value=id_to_fov_facing
    ), unittest.mock.patch.object(
        session, 'get_primary_camera_id', return_value='0'
    ):
      classification = session.classify_camera_ids()
      self.assertEqual(classification.primary_ids, ['0'])
      self.assertEqual(classification.virtual_cropped_ids, [])
      self.assertEqual(classification.details['2'].status, 'secondary_optical')
      self.assertIsNone(classification.details['2'].parent_id)
      self.assertFalse(session.is_virtual_cropped_camera('2'))


if __name__ == '__main__':
  unittest.main()

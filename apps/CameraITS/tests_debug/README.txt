Running Debug Tests
===================

Debug tests located under tests_debug/ are tests that still have value,
but are excluded from the mandatory set of tests. Potentially, they could
be added back in the future to the test suite depending on need.

Tests generally fall into 2 categories:
  1. scene0 fast-FAIL tests to do analysis on a failure mechanism without
     a full setup.
  2. tests that have been implemented for a future feature that are not
     yet mandated, but take up test time.

Debug tests can be executed individually from the CameraITS root directory
using python and specifying your configuration file.

Example command:
$ python tests_debug/scene0/test_metadata.py -c config.yml

Note: Make sure your config.yml is populated with the proper DUT and tablet
(if needed) serial numbers for your test setup.

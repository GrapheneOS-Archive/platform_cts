Running Debug Tests
===================

Debug tests located under tests_debug/ can be executed individually from
the CameraITS root directory using python and specifying your configuration
file.

Example command:
$ python tests_debug/scene0/test_metadata.py -c config.yml

Note: Make sure your config.yml is populated with the proper DUT and tablet
(if needed) serial numbers for your test setup.

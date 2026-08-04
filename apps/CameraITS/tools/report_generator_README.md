# Camera ITS HTML Report Generator

## Overview

The `report_generator` is a tool that parses Android Camera Image Test Suite (ITS) test results (Mobly outputs) and generates a self-contained, interactive HTML report.

It allows developers and testers to quickly visualize test results, see passing/failing scenes, review captured images, and inspect extracted performance metrics and logcats.

## Features

- **Recursive Directory Parsing**: Scans Mobly test output directories (e.g., `cam_id_0`, `TEST_BED_TABLET_SCENES`).
- **Metric Extraction**: Uses regular expressions to extract specific failure metrics (e.g., RGB variance, zoom ratios, AE/AWB/AF states) from `test_log.DEBUG` for supported test classes.
- **Embedded Media**: Embeds images and logcat logs as Base64/text directly into the HTML file, making it completely self-contained and easy to share.
- **Interactive Web UI**: Provides a modern, responsive web interface with filters, modals for images/logs, and side-by-side comparisons.

## Usage

The HTML report generator is automatically integrated into the Camera ITS test runners. Reports are generated automatically at the end of full suite executions (via `run_all_tests.py`) and single test runs (via `its_base_test.py`).

You can also invoke the tool manually to generate or regenerate reports.

### Full Test Suite Report

To manually generate a report for a full execution directory (containing one or more camera IDs):

```bash
python3 apps/CameraITS/tools/report_generator.py <path_to_base_dir>
```

This will generate a file named `CameraITS_<folder_name>_report.html` in the base directory.

### Single Run Report

The tool can also be invoked programmatically to generate a report for a single test run:

```python
import report_generator

report_generator.generate_report_for_single_run(
    run_dir="/path/to/run_dir",
    camera_id="0",
    scene_name="scene1_1",
    device_info={"fingerprint": "...", "product": "...", "build_id": "..."},
)
```

## Architecture

The tool is split into three main modules:

1. **`report_result_parser.py`**: Handles parsing of `test_summary.yaml`, Mobly directories, image embedding, and regex-based metric extraction.
2. **`report_html_generator.py`**: Contains the full HTML, CSS, and JS template and logic to render the structured data into the final HTML file.
3. **`report_generator.py`**: The main entry point and wrapper that coordinates the parsing and generation process.

## Running Tests

Unit tests are automatically discovered and executed using the main test runner. To run all unit tests in the `tools` directory:

```bash
export CAMERA_ITS_TOP=$PWD/apps/CameraITS
export PYTHONPATH=$CAMERA_ITS_TOP/utils:$CAMERA_ITS_TOP/tools
python3 apps/CameraITS/tools/run_all_unit_tests.py
```

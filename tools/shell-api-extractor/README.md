# Indirect API Extraction Tools for xTS: Shell & AIDL API Mappers

This directory contains static analysis tools designed to bridge the gap between **indirect test invocations** (shell command executions and direct AIDL IPC calls) and the corresponding **Android public/system Java APIs**.

* **`shell-api-extractor`** ([extract.py](extract.py)): Maps shell commands (`cmd <service> <subcommand>`, `settings`, `device_config`, `setprop`, etc.) to their underlying system service methods.
* **`aidl-api-extractor`** ([extract_aidl.py](extract_aidl.py)): Maps AIDL interface calls back to high-level public and `@SystemApi` `Manager` class methods.

---

## 1. Background: Why We Need to Collect Indirect API Data

### The Problem with Traditional API Coverage & Mapping

In Android Compatibility Test Suite (CTS) and broader xTS testing, test suites traditionally measure API coverage and establish test-to-API dependencies by scanning direct Java/Kotlin bytecode invocations (e.g., a test directly calling `ConnectivityManager.getActiveNetwork()`).

However, in practice, a large portion of platform capabilities and system services are exercised **indirectly**:

1. **Shell Command Invocations**:
   Tests frequently configure device state, trigger platform flows, or assert behavior via adb/shell commands using APIs such as `UiAutomation.executeShellCommand()`, `UiDevice.executeShellCommand()`, `ProcessBuilder.start()`, or `ShellExecutor.executeShellCommand()`.
   * *Example*: `cmd allowlist add-packages ...`, `cmd wifi ...`, `settings put ...`, `device_config put ...`, `setprop ...`, or `bmgr backupnow ...`.
   * *Limitation*: Traditional static analysis and runtime bytecode tools only see a generic method call (`executeShellCommand(String)`) with an opaque string argument. The underlying system service APIs and platform entry points appear completely uncalled and untested.

2. **AIDL Client Proxy Invocations**:
   Many tests and test libraries bypass high-level SDK `Manager` wrappers and interact directly with internal AIDL binder proxies (e.g., `android.net.IConnectivityManager$Stub$Proxy.getActiveNetwork(...)`).
   * *Limitation*: Bytecode scanners identify the call to the AIDL stub/proxy interface rather than attributing the test coverage to the public/system `@SystemApi` `Manager` API (e.g., `ConnectivityManager.getActiveNetwork()`).

### Impact on the Android Ecosystem

* **Underreported API Coverage**: Official API coverage metrics underestimate the actual extent to which Android APIs are validated by CTS/xTS, showing false gaps in coverage dashboards.
* **Broken Dependency Graphs**: When a platform API or system service implementation is modified, dependency analysis cannot identify tests that validate it via shell commands or AIDL calls.
* **Impaired xTS Targeted Testing**: Presubmit and CI test selection algorithms cannot reliably select the minimal set of xTS tests needed to validate a code change, leading to either missed regressions or unnecessary, expensive full test suite executions.

---

## 2. How the Mappings Are Generated & Why Source File Visibility Is Required

### Architecture Overview

```mermaid
graph TD
    subgraph Build Time
        A1[System Service Sources / ShellCommand Handlers] -->|extract.py| B1[(shell_commands_map.json)]
        A2[AIDL Interfaces & Manager Sources] -->|extract_aidl.py| B2[(aidl_map.json)]
        C[CTS Test Jars] -->|cts-api-map / cts-api-coverage| D[Static API Resolver]
        B1 --> D
        B2 --> D
        D --> E[cts-api-map-report.xml]
    end

    subgraph Runtime Execution
        F[xTS Test Run with EMMA_API_MAPPER=true] -->|ASM Bytecode Hooks| G[Device Logcat Output]
        G -->|Logcat Post-Processor| H[Runtime API Resolver]
        B1 --> H
        B2 --> H
        H --> I[Dynamic API Coverage & Mapping Report]
    end
```

### 1. `shell-api-extractor` ([extract.py](extract.py))

* **Input**: Java source files implementing `ShellCommand` subclasses (or CLI service handlers like `SettingsService`, `DeviceConfigService`, `SystemProperties`, etc.).
* **Process**:
  1. Identifies `ShellCommand` handlers across the codebase.
  2. Parses the Abstract Syntax Tree (AST) of the `onCommand(String cmd)` method, traversing `switch(cmd)` blocks, `if-else` branches, and command dispatch routines.
  3. Extracts supported subcommands (e.g., `clear-shell-allowlist`, `add-packages`, `get`, `put`).
  4. Traces the method invocations inside each branch to identify the target backend system service class, method name, and parameter types.
  5. Resolves the service name registered in `ServiceManager` (e.g., via `Context.*_SERVICE`, `@SystemService`, or known service name tables).
* **Output (`shell_commands_map.json`)**:
  ```json
  {
    "allowlist": {
      "clear-shell-allowlist": [
        {
          "package": "com.android.server.allowlist",
          "class": "AllowlistService",
          "method": "clearShellAllowlist",
          "parameters": []
        }
      ],
      "add-packages": [
        {
          "package": "com.android.server.allowlist",
          "class": "AllowlistService",
          "method": "addPackages",
          "parameters": ["java.util.List<java.lang.String>"]
        }
      ]
    }
  }
  ```

> [!NOTE]
> **Method Overloading & Parameter Disambiguation in Shell Commands:**
> Subcommands map to an array of method targets containing full parameter types (e.g. `parameters: ["java.util.List<java.lang.String>"]`). This ensures that backend methods sharing the same name but different signatures can be disambiguated during static dependency resolution.

### 2. `aidl-api-extractor` ([extract_aidl.py](extract_aidl.py))

* **Input**: AIDL interface files (`.aidl`) and Java `*Manager.java` classes across `frameworks/base` and mainline modules.
* **Process**:
  1. Parses all `.aidl` interface files to build an index of AIDL interface definitions, method names, and full parameter signatures.
  2. Scans `*Manager.java` classes to locate fields holding AIDL client interfaces (types implementing `android.os.IInterface`).
  3. Analyzes each public/system method in the `Manager` class to detect calls made to the underlying AIDL interface.
  4. Correlates the AIDL method signature to the public/system `Manager` API.
* **Output (`aidl_map.json`)**:
  ```json
  {
    "android.net": {
      "IConnectivityManager": {
        "getActiveNetwork()": {
          "method": "getActiveNetwork",
          "parameters": [],
          "mapped_api": {
            "package": "android.net",
            "class": "ConnectivityManager",
            "method": "getActiveNetwork",
            "parameters": []
          }
        }
      }
    }
  }
  ```

> [!NOTE]
> **Signature-Level AIDL to Manager Disambiguation:**
> AIDL interface methods are indexed by their exact signature (e.g. `getActiveNetwork()` or `registerCallback(NetworkRequest, Messenger)`). When a `Manager` class delegates to an AIDL service method, the extractor correlates parameter types and JVM descriptors so that overloaded `Manager` methods accurately map to their specific AIDL counterparts.

---

### Why We Need Source File Visibility

Both tools run as static analyzers during the Android platform build inside Soong `genrule` targets defined in [Android.bp](Android.bp):

* `genrule { name: "shell_commands_map_json", ... }`
* `genrule { name: "aidl_map_json", ... }`

#### Soong Build Visibility Rules
In Android's build system (Soong), a module in `cts/tools/shell-api-extractor` cannot reference source files or `filegroup`s located in other packages (such as `frameworks/base` or `packages/modules/*`) unless those `filegroup`s explicitly grant visibility to `//cts/tools/shell-api-extractor`.

> [!IMPORTANT]
> **Impact of Missing Visibility:**
> 1. **Build Breakage**: If `shell_commands_map_json` or `aidl_map_json` references a `filegroup` without granted visibility, Soong will fail with a visibility violation during build evaluation.
> 2. **Missing Mappings**: If a service's or module's source files cannot be included in the tool's input, its shell commands and AIDL interfaces will be absent from the generated databases, leading to unmapped API calls and blind spots in test mapping.

#### What API Owners Need to Do
To ensure your module's shell commands and AIDL interfaces are recognized:

1. **Grant Visibility**: In your module's `Android.bp`, ensure your source `filegroup` includes `//cts/tools/shell-api-extractor` in its `visibility` list:
   ```blueprint
   filegroup {
       name: "my-service-sources",
       srcs: ["src/**/*.java"],
       visibility: [
           "//cts/tools/shell-api-extractor",
           "//frameworks/base/services",
           // ...
       ],
   }
   ```
2. **Include in Extractor Targets**: Add `:my-service-sources` to the `srcs` list of `shell_commands_map_json` and/or `aidl_map_json` in [Android.bp](Android.bp).

> [!TIP]
> **Service Name Overrides:**
> If your service name in `ServiceManager` does not match the default naming conventions or `Context.*_SERVICE` constants, add a mapping entry to `SERVICE_NAME_OVERRIDES` in [extract.py](extract.py).

---

## 3. How the Collected Data Is Used

The generated mapping databases enable an end-to-end pipeline spanning both static build analysis and dynamic runtime test execution:

### 1. Accurate API Coverage Reporting (`cts-api-coverage`)
* **Static Resolution**: During CTS build time, `cts-api-map` / `cts-api-coverage` inspects test binaries. When it encounters shell execution APIs or AIDL invocations, it looks up the command string or AIDL signature in `shell_commands_map.json` and `aidl_map.json`.
* **Complete Attribution**: Indirect calls are resolved back to public/system APIs and recorded in `cts-api-map-report.xml`. API owners receive an accurate, comprehensive picture of which APIs are tested by CTS without false coverage gaps.

### 2. Runtime Dynamic Mapping via `EMMA_API_MAPPER`
* During instrumented xTS test execution (`EMMA_API_MAPPER=true`), bytecode hooks in `MethodCallHookingAdapter` intercept shell execution methods and AIDL client calls:
  * **Shell Command Logcat**:
    ```
    I/ApiMapperHelperRule: #shell: android.net.cts.WifiTest:testScan:android/app/UiAutomation:executeShellCommand -> cmd wifi start-scan
    ```
  * **AIDL Call Logcat**:
    ```
    I/ApiMapperHelperRule: #call: android.net.cts.ConnectivityTest:testActiveNetwork:android.net.IConnectivityManager$Stub$Proxy:getActiveNetwork:()Landroid/net/Network;
    ```
* A host-side post-processor matches these log entries against `shell_commands_map.json` and `aidl_map.json` to map runtime dynamic calls to their corresponding backend system service or public Manager APIs.

> [!NOTE]
> Bytecode instrumentation via `EMMA_API_MAPPER=true` is injected transparently at build time. Tests do not need any source modifications to participate in dynamic call collection.

### 3. xTS Targeted Testing (Smart Test Selection)
* **Change-to-Test Mapping**: When a developer or API owner submits a change (CL) affecting a system service or Manager implementation, the build and test infrastructure queries the inverted mapping database.
* **Precise Test Selection**: The CI system can identify the exact subset of CTS/xTS test methods that exercise that service—even if the tests invoke the functionality via shell commands or AIDL proxies.
* **Faster Presubmit & Resource Savings**: Eliminates the need to run monolithic test suites for targeted changes, significantly reducing presubmit test execution times and infrastructure resource consumption while maintaining rigorous test coverage.

---

## 4. Summary of Files in this Directory

| File | Description |
| :--- | :--- |
| [Android.bp](Android.bp) | Build targets defining `shell-api-extractor`, `aidl-api-extractor`, and the `genrule`s generating `shell_commands_map.json` and `aidl_map.json`. |
| [extract.py](extract.py) | Python static analysis tool for extracting shell command to Java service API mappings. |
| [extract_aidl.py](extract_aidl.py) | Python static analysis tool for extracting AIDL interface to Manager API mappings. |
| [extract_test.py](extract_test.py) | Unit tests verifying extraction logic for shell command handlers. |
| [extract_aidl_test.py](extract_aidl_test.py) | Unit tests verifying extraction logic for AIDL interface to Manager mappings. |

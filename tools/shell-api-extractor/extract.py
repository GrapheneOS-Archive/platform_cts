import re
import sys
import json
import os
import argparse

SERVICE_NAME_OVERRIDES = {
    "WifiP2pManager": "wifip2p",
    "WifiManager": "wifi",
    "WifiServiceImpl": "wifi",
    "NfcService": "nfc",
    "IPackageManager": "package",
    "IAllowlistService": "allowlist",
    "AllowlistService": "allowlist",
    "IContentService": "content",
    "StatusBarManagerService": "statusbar",
    "IWebViewUpdateService": "webviewupdate",
    "LockPatternUtils": "locksettings",
    "IGrammaticalInflectionManager": "grammatical_inflection",
    "IAlarmManager": "alarm",
    "ILocaleManager": "locale",
    "ThemeManagerInternal": "theme",
    "IRecoverySystem": "recovery",
    "RecoverySystem": "recovery",
    "IAuthenticationPolicyService": "authentication_policy",
    "IDreamManager": "dreams",
    "DreamManagerService": "dreams",
    "IResourcesManager": "resources",
    "NetworkPolicyManagerService": "netpolicy",
    "NetworkPolicyManagerShellCommand": "netpolicy",
    "NetworkPolicyManager": "netpolicy",
    "INetworkPolicyManager": "netpolicy",
    "Bmgr": "bmgr",
    "IBackupManager": "bmgr",
    "IAppFunctionManager": "appfunctions",
    "AutofillManagerService": "autofill",
    "ITelecomService": "telecom",
    "ISafetyCenterManager": "safety_center",
    "IRoleManager": "role",
    "ProfilingService": "profiling",
    "HealthConnectServiceImpl": "healthconnect",
    "IVoiceInteractionManagerService": "voiceinteraction",
    "VoiceInteractionManagerServiceStub": "voiceinteraction",
    "VoiceInteractionManagerService": "voiceinteraction",
    "IConfigStore": "configstore",
    "ITelephony": "phone",
    "ContextHubService": "contexthub",
    "ThreadNetworkService": "thread_network",
    "ThreadNetworkControllerService": "thread_network",
    "UwbServiceImpl": "uwb",
    "IAppOpsService": "appops",
    "AppOpsService": "appops",
    "IDeviceIdleController": "deviceidle",
    "DeviceIdleController": "deviceidle",
    "WindowManagerService": "window",
    "IWindowManager": "window",
    "DevicePolicyManagerService": "dpm",
    "DevicePolicyManager": "dpm",
    "IDevicePolicyManager": "dpm",
    "SettingsService": "settings",
    "DeviceConfigService": "device_config",
    "InputMethodManagerService": "ime",
    "ImeShellCommandController": "ime",
    "IInputMethodManager": "ime",
    "ImeShellCommand": "ime",
    "InputManagerService": "input",
    "InputShellCommand": "input",
    "IInputManager": "input",
    "InputManager": "input",
    "Input": "input",
    "Ime": "ime",
    "input_method": "ime",
    "SensorService": "sensorservice",
    "Trace": "perfetto"
}

_CLASS_FILE_CACHE = {}
_CLASS_INDEX = None
_CLASS_DETAILS_CACHE = {}

COMMON_SOURCE_ROOTS = [
    "frameworks/base/core/java",
    "frameworks/base/services/core/java",
    "frameworks/base/services/backup/java",
    "frameworks/base/services/devicepolicy/java",
    "frameworks/base/services/usage/java",
    "frameworks/base/services/companion/java",
    "frameworks/base/services/accessibility/java",
    "frameworks/base/cmds",
    "frameworks/base/packages/SettingsProvider/src",
    "packages/modules/ConfigInfrastructure/framework/java",
    "packages/modules/Wifi/service/java",
    "packages/modules/Permission/service/java",
    "packages/modules/Bluetooth/service/src",
]

EXCLUDED_METHOD_CALLS = {
    # Java keywords and control structures
    "if", "while", "switch", "catch", "for", "super", "this", "synchronized",
    # Basic parsers and string utilities
    "parseInt", "parseLong", "parseFloat", "parseBoolean", "equalsIgnoreCase", "equals", "parseUserId",
    # Output and logging
    "println", "print", "printf", "log", "showUsage",
    # Shell argument parsing and standard handlers
    "getNextArgRequired", "getNextOption", "getOutPrintWriter", "getErrPrintWriter",
    "enforceCallingOrSelfPermission", "checkRootPermission", "getContext",
    "peekNextArg", "getNextArg", "nextArg", "waitForCompletion", "handleRemoteException",
}

def build_class_index(root_dir):
    global _CLASS_INDEX
    root_dir = os.path.abspath(root_dir)
    if _CLASS_INDEX is not None and _CLASS_INDEX.get("__root__") == root_dir:
        return _CLASS_INDEX
    _CLASS_INDEX = {"__root__": root_dir}
    found_any = False
    for r in COMMON_SOURCE_ROOTS:
        base = os.path.join(root_dir, r)
        if os.path.exists(base):
            found_any = True
            for root, dirs, files in os.walk(base):
                for f in files:
                    if f.endswith(".java") or f.endswith(".aidl"):
                        cname = f.rsplit(".", 1)[0]
                        _CLASS_INDEX.setdefault(cname, []).append(os.path.join(root, f))
    if not found_any:
        exclude_dirs = {"out", "prebuilts", "development", "cts", "sdk", "tools", "test", "tests", ".git", "test-apps"}
        for root, dirs, files in os.walk(root_dir):
            dirs[:] = [d for d in dirs if d not in exclude_dirs and not d.endswith("test") and not d.endswith("tests")]
            for f in files:
                if f.endswith(".java") or f.endswith(".aidl"):
                    cname = f.rsplit(".", 1)[0]
                    _CLASS_INDEX.setdefault(cname, []).append(os.path.join(root, f))
    return _CLASS_INDEX

def find_class_file(root_dir, current_file_path, class_name):
    root_dir = os.path.abspath(root_dir)
    cache_key = (root_dir, current_file_path, class_name)
    if cache_key in _CLASS_FILE_CACHE:
        return _CLASS_FILE_CACHE[cache_key]

    # 1. Same directory
    if current_file_path:
        current_dir = os.path.dirname(current_file_path)
        for ext in [".java", ".aidl"]:
            path = os.path.join(current_dir, class_name + ext)
            if os.path.exists(path):
                _CLASS_FILE_CACHE[cache_key] = path
                return path

    fqn = None
    # 2. Parse imports in current file to find fully qualified name
    if current_file_path and os.path.exists(current_file_path):
        with open(current_file_path, 'r', errors='ignore') as f:
            content = f.read()

        import_match = re.search(r'import\s+(?:static\s+)?([\w.]+)\.' + re.escape(class_name) + r'\s*;', content)
        if import_match:
            fqn = import_match.group(1) + "." + class_name

    # 3. Look up in indexed class map
    index = build_class_index(root_dir)
    candidates = index.get(class_name, [])
    if candidates:
        if fqn:
            rel_expected = fqn.replace(".", "/")
            for cand in candidates:
                if cand.endswith(rel_expected + ".java") or cand.endswith(rel_expected + ".aidl"):
                    _CLASS_FILE_CACHE[cache_key] = cand
                    return cand
        _CLASS_FILE_CACHE[cache_key] = candidates[0]
        return candidates[0]

    _CLASS_FILE_CACHE[cache_key] = None
    return None

def strip_comments(text):
    return re.sub(
        r'(//.*?$)|(/\*.*?\*/)|("(?:\\.|[^\\"])*")',
        lambda m: m.group(3) if m.group(3) else "",
        text,
        flags=re.MULTILINE | re.DOTALL,
    )

def resolve_type(type_str, package, imports, root_dir):
    type_str = re.sub(r'@\w+(?:\([^)]*\))?\s+', '', type_str).strip()
    type_str = re.sub(r'\b(in|out|inout)\s+', '', type_str).strip()

    parts = type_str.split()
    if parts:
        type_str = parts[-1]

    if '.' in type_str:
        return type_str

    if type_str in ["int", "long", "boolean", "float", "double", "char", "byte", "short", "void"]:
        return type_str

    for imp in imports:
        if imp.endswith("." + type_str):
            return imp
        if imp.endswith(".*"):
            pass

    if type_str in ["String", "Integer", "Long", "Boolean", "Float", "Double", "Byte", "Short", "Character", "Object", "Exception", "Throwable", "List", "Map", "Set"]:
        if type_str in ["List", "Map", "Set"]:
             return "java.util." + type_str
        return "java.lang." + type_str

    return type_str

def parse_parameters(params_str, package, imports, file_path, root_dir):
    if not params_str.strip():
        return []

    resolved_params = []
    params = []
    current_param = []
    bracket_count = 0
    for char in params_str:
        if char == ',' and bracket_count == 0:
            params.append("".join(current_param).strip())
            current_param = []
        else:
            if char == '<':
                bracket_count += 1
            elif char == '>':
                bracket_count -= 1
            current_param.append(char)
    if current_param:
        params.append("".join(current_param).strip())

    for param in params:
        cleaned_param = re.sub(r'@\w+(?:\([^)]*\))?\s+', '', param).strip()
        cleaned_param = re.sub(r'\b(in|out|inout)\s+', '', cleaned_param).strip()

        parts = cleaned_param.split()
        if len(parts) >= 2:
            if parts[0] == "final":
                type_part = parts[1]
            else:
                type_part = parts[0]
        elif len(parts) == 1:
            type_part = parts[0]
        else:
            continue

        generic_match = re.match(r'([\w.]+)<(.*)>', type_part)
        if generic_match:
            base_type = generic_match.group(1)
            generic_args = generic_match.group(2)
            resolved_base = resolve_type(base_type, package, imports, root_dir)
            resolved_args = []
            for arg in generic_args.split(","):
                 resolved_args.append(resolve_type(arg.strip(), package, imports, root_dir))
            resolved_params.append(f"{resolved_base}<{','.join(resolved_args)}>")
        else:
            resolved_type_str = resolve_type(type_part, package, imports, root_dir)
            if '.' not in resolved_type_str and resolved_type_str not in ["int", "long", "boolean", "float", "double", "char", "byte", "short", "void"]:
                class_dir = os.path.dirname(file_path)
                if os.path.exists(os.path.join(class_dir, resolved_type_str + ".java")) or os.path.exists(os.path.join(class_dir, resolved_type_str + ".aidl")):
                     resolved_type_str = package + "." + resolved_type_str
            resolved_params.append(resolved_type_str)

    return resolved_params

def parse_class_details(file_path, target_method, root_dir):
    cache_key = (file_path, target_method)
    if cache_key in _CLASS_DETAILS_CACHE:
        return _CLASS_DETAILS_CACHE[cache_key]

    if not os.path.exists(file_path):
        return "", []

    with open(file_path, 'r', errors='ignore') as f:
        content = f.read()

    pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
    package = pkg_match.group(1) if pkg_match else ""

    imports = []
    import_matches = re.findall(r'import\s+(?:static\s+)?([\w.*]+)\s*;', content)
    for imp in import_matches:
        imports.append(imp)

    # Search for method signature
    method_pattern = re.compile(r'\b(?:public|protected|private|static|final|synchronized|abstract|default|native)\s+[^;={}]*\b' + re.escape(target_method) + r'\s*\(([^)]*)\)\s*(?:throws\s+[\w.,\s]+)?\s*[{;]')
    m = method_pattern.search(content)
    if m:
        params_str = m.group(1)
        resolved_params = parse_parameters(params_str, package, imports, file_path, root_dir)
        res = (package, resolved_params)
        _CLASS_DETAILS_CACHE[cache_key] = res
        return res

    idx = 0
    while True:
        match_idx = content.find(target_method + "(", idx)
        if match_idx == -1:
            break

        end_idx = content.find(")", match_idx)
        if end_idx != -1:
            params_str = content[match_idx + len(target_method) + 1 : end_idx]
            after_params = content[end_idx+1:end_idx+100].strip()
            pre_content = content[max(0, match_idx-50):match_idx]
            is_call = False
            if pre_content.strip().endswith(".") or "new " in pre_content or "=" in pre_content or "(" in pre_content:
                 is_call = True

            if not is_call and (after_params.startswith("{") or after_params.startswith("throws") or after_params.startswith(";")):
                 resolved_params = parse_parameters(params_str, package, imports, file_path, root_dir)
                 res = (package, resolved_params)
                 _CLASS_DETAILS_CACHE[cache_key] = res
                 return res
        idx = match_idx + 1

    res = (package, [])
    _CLASS_DETAILS_CACHE[cache_key] = res
    return res

def parse_commands_from_body(body, cmd_var_name, constants):
    detected_commands = []
    cases = re.findall(r'case\s+"([^"]+)"\s*(?:->|:)\s*(?:return\s+)?(\w+)\s*\(', body)
    for cmd, handler in cases:
        detected_commands.append((cmd, handler))
    cases_const = re.findall(r'case\s+(\w+)\s*(?:->|:)\s*(?:return\s+)?(\w+)\s*\(', body)
    for const_name, handler in cases_const:
        if const_name in constants:
            detected_commands.append((constants[const_name], handler))
        else:
             detected_commands.append((const_name, handler))
    if_equals = re.findall(r'if\s*\(\s*' + re.escape(cmd_var_name) + r'\.equals\(\s*(\w+|"[^"]+")\s*\)\s*\)\s*\{\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_rev = re.findall(r'if\s*\(\s*(\w+|"[^"]+")\.equals\(\s*' + re.escape(cmd_var_name) + r'\s*\)\s*\)\s*\{\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_rev:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_nobrace = re.findall(r'if\s*\(\s*' + re.escape(cmd_var_name) + r'\.equals\(\s*(\w+|"[^"]+")\s*\)\s*\)\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_nobrace:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_rev_nobrace = re.findall(r'if\s*\(\s*(\w+|"[^"]+")\.equals\(\s*' + re.escape(cmd_var_name) + r'\s*\)\s*\)\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_rev_nobrace:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    return detected_commands

def get_method_body_and_cmd_var(content, method_name):
    pattern = re.compile(r'\b(?:public|protected|private|static|final|synchronized|abstract|default)\s+[^;={}]*\b' + re.escape(method_name) + r'\s*\(([^)]*)\)\s*(?:throws\s+[\w.,\s]+)?\s*\{')
    match = pattern.search(content)
    if not match:
        pattern2 = re.compile(r'\b' + re.escape(method_name) + r'\s*\(([^)]*)\)\s*(?:throws\s+[\w.,\s]+)?\s*\{')
        match = pattern2.search(content)
    if match:
        params_list = match.group(1)
        cmd_var_name = None
        params = params_list.split(",")
        for param in params:
            param = param.strip()
            param_match = re.search(r'(?:final\s+)?String\s+(\w+)', param)
            if param_match:
                cmd_var_name = param_match.group(1)
                break
        body_start = match.end() - 1
        brace_count = 1
        idx = body_start + 1
        body_chars = []
        while idx < len(content) and brace_count > 0:
            char = content[idx]
            if char == '{':
                brace_count += 1
            elif char == '}':
                brace_count -= 1
            if brace_count > 0:
                body_chars.append(char)
            idx += 1
        return "".join(body_chars), cmd_var_name
    return None, None

def extract_mappings(file_path, root_dir):
    class_name_default = os.path.basename(file_path).replace(".java", "")
    if file_path in ["setprop", "SystemProperties"] or class_name_default == "SystemProperties":
        sys_prop_file = find_class_file(root_dir, "", "SystemProperties")
        if sys_prop_file and os.path.exists(sys_prop_file):
            pkg, params = parse_class_details(sys_prop_file, "set", root_dir)
            return {
                "setprop": [{
                    "package": pkg or "android.os",
                    "class": "SystemProperties",
                    "method": "set",
                    "parameters": params or ["java.lang.String", "java.lang.String"]
                }]
            }, "SystemProperties"
        raise FileNotFoundError("SystemProperties.java not found")

    if file_path in ["perfetto", "Trace"] or class_name_default == "Trace":
        trace_file = find_class_file(root_dir, "", "Trace")
        if trace_file and os.path.exists(trace_file):
            pkg, params = parse_class_details(trace_file, "registerWithPerfetto", root_dir)
            return {
                "perfetto": [{
                    "package": pkg or "android.os",
                    "class": "Trace",
                    "method": "registerWithPerfetto",
                    "parameters": params or []
                }]
            }, "Trace"
        raise FileNotFoundError("Trace.java not found")

    if file_path in ["sensorservice", "SensorService"] or class_name_default == "SensorService":
        sensor_file = find_class_file(root_dir, "", "SensorService")
        if sensor_file and os.path.exists(sensor_file):
            pkg, params = parse_class_details(sensor_file, "onStart", root_dir)
            return {
                "sensorservice": [{
                    "package": pkg or "com.android.server.sensors",
                    "class": "SensorService",
                    "method": "onStart",
                    "parameters": params or []
                }]
            }, "SensorService"
        raise FileNotFoundError("SensorService.java not found")

    if not os.path.exists(file_path):
        raise FileNotFoundError(f"File not found: {file_path}")

    with open(file_path, 'r', errors='ignore') as f:
        content = f.read()

    # 1. Find constants
    constants = {}
    const_matches = re.findall(r'(?:private|public|protected|static|final|\s)+String\s+(\w+)\s*=\s*"([^"]+)"\s*;', content)
    for name, val in const_matches:
        constants[name] = val

    # 2. Find candidate fields
    fields = re.findall(r'(?:private|public|protected)\s+(?:static\s+)?(?:final\s+)?([\w$]+)\s+(\w+)\s*(?:=.*?)?;', content)
    candidate_fields = {}

    exclude_types = [
        "String", "int", "boolean", "long", "float", "double", "char", "byte", "short",
        "Integer", "Long", "Float", "Double", "Boolean", "Character", "Byte", "Short",
        "PrintWriter", "ShellCallback", "ResultReceiver", "FileDescriptor", "LogUtil", "Path", "File", "Context", "IBinder",
        "List", "Map", "Set", "ArrayList", "HashMap", "HashSet", "SparseArray", "ArrayMap", "IntArray", "Pair",
        "Object", "Class", "Thread", "Executor", "BiConsumer", "Runnable",
        "Duration", "Injector", "NotificationHelper", "HandoffControllerCache",
        "return", "throw", "Shell", "BinderService", "LocalService", "Lifecycle",
        "Bundle", "AttributionSource", "IContentProvider"
    ]

    for f_type, f_name in fields:
        if f_type not in exclude_types and not f_type.endswith("Internal") and not f_type.endswith("LocalService"):
             candidate_fields[f_name] = f_type
    if not candidate_fields:
        class_name = os.path.basename(file_path).replace(".java", "")
        cons_match = re.search(r'public\s+' + re.escape(class_name) + r'\s*\((.*?)\)', content)
        if cons_match:
            args = cons_match.group(1).split(",")
            for arg in args:
                parts = arg.strip().split()
                if len(parts) >= 2:
                    if parts[0] == "final" and len(parts) >= 3:
                        arg_type, arg_name = parts[1], parts[2]
                    elif parts[0] != "final":
                        arg_type, arg_name = parts[0], parts[1]
                    else:
                        continue
                    if arg_type not in exclude_types:
                        assign_match = re.search(r'(\w+)\s*=\s*' + re.escape(arg_name), content)
                        if assign_match:
                            candidate_fields[assign_match.group(1)] = arg_type

    service_class_resolved = None
    # Pass 0: Filename heuristic
    class_name_from_file = os.path.basename(file_path).replace(".java", "")
    service_name_candidate = class_name_from_file
    suffixes = ["ShellCommandController", "ShellCommand", "ShellCommandHandler", "CommandHandler", "Shell", "ShellCommandFacade"]
    for suffix in suffixes:
        if service_name_candidate.endswith(suffix):
            service_name_candidate = service_name_candidate[:-len(suffix)]
            break
    service_target = find_class_file(root_dir, file_path, service_name_candidate + "Service")
    if service_target:
        service_name_candidate = service_name_candidate + "Service"

    if (service_name_candidate.endswith("Service") or
        service_name_candidate.endswith("Controller") or
        service_name_candidate.endswith("Manager") or
        "I" + service_name_candidate in SERVICE_NAME_OVERRIDES or
        service_name_candidate in SERVICE_NAME_OVERRIDES):
        service_class_resolved = service_name_candidate
    elif class_name_from_file in SERVICE_NAME_OVERRIDES:
        service_class_resolved = class_name_from_file

    if not service_class_resolved and candidate_fields:
        # Pass 1: ServiceImpl
        for var_name, class_name in candidate_fields.items():
            if class_name.endswith("ServiceImpl"):
                service_class_resolved = class_name
                break
        # Pass 2: Service
        if not service_class_resolved:
            for var_name, class_name in candidate_fields.items():
                if class_name.endswith("Service"):
                    service_class_resolved = class_name
                    break
        # Pass 3: Interface (I...) or Stub
        if not service_class_resolved:
            for var_name, class_name in candidate_fields.items():
                if (class_name.endswith("Stub") or
                    (class_name.startswith("I") and len(class_name) > 1 and class_name[1].isupper() and
                     not class_name.endswith("Callback") and not class_name.endswith("Listener") and
                     class_name != "IShellCommand")):
                    service_class_resolved = class_name
                    break
        # Pass 4: Manager
        if not service_class_resolved:
            for var_name, class_name in candidate_fields.items():
                if class_name.endswith("Manager"):
                    service_class_resolved = class_name
                    break

    _FILE_METHOD_CACHE = {}

    def get_method_body_from_content(m_name):
        if m_name in _FILE_METHOD_CACHE:
            return _FILE_METHOD_CACHE[m_name]
        pattern = re.compile(r'\b(?:public|protected|private|static|final|synchronized|abstract|default)\s+[^;={}]*\b' + re.escape(m_name) + r'\s*\([^)]*\)\s*(?:throws\s+[\w.,\s]+)?\s*\{')
        def_match = pattern.search(content)
        if not def_match:
            pattern2 = re.compile(r'\b' + re.escape(m_name) + r'\s*\([^)]*\)\s*(?:throws\s+[\w.,\s]+)?\s*\{')
            def_match = pattern2.search(content)
        if not def_match:
            _FILE_METHOD_CACHE[m_name] = None
            return None
        h_start_idx = def_match.end() - 1
        h_body_chars = []
        h_brace_count = 0
        h_idx = h_start_idx
        while h_idx < len(content):
            h_char = content[h_idx]
            if h_char == '{':
                h_brace_count += 1
            elif h_char == '}':
                h_brace_count -= 1
            h_body_chars.append(h_char)
            if h_brace_count == 0:
                break
            h_idx += 1
        res = "".join(h_body_chars)
        _FILE_METHOD_CACHE[m_name] = res
        return res

    _RESOLVE_SERVICE_CACHE = {}

    def resolve_service_call(method_name, visited=None):
        if visited is None:
            visited = set()
        if method_name in visited:
            return None, None
        visited.add(method_name)

        if method_name in _RESOLVE_SERVICE_CACHE:
            return _RESOLVE_SERVICE_CACHE[method_name]

        handler_body = get_method_body_from_content(method_name)
        if not handler_body:
            _RESOLVE_SERVICE_CACHE[method_name] = (None, None)
            return None, None

        for var_name, class_name in candidate_fields.items():
            service_call_match = re.search(r'\b' + re.escape(var_name) + r'\.(\w+)\s*\(', handler_body)
            if service_call_match:
                res = (class_name, service_call_match.group(1))
                _RESOLVE_SERVICE_CACHE[method_name] = res
                return res

        calls = re.findall(r'\b(\w+)\s*\(', strip_comments(handler_body))
        for call in calls:
            if call not in visited and call not in EXCLUDED_METHOD_CALLS:
                res_class, res_method = resolve_service_call(call, visited)
                if res_class and res_method:
                    _RESOLVE_SERVICE_CACHE[method_name] = (res_class, res_method)
                    return (res_class, res_method)

        _RESOLVE_SERVICE_CACHE[method_name] = (None, None)
        return None, None

    # 3. Extract onCommand or run method body
    on_command_match = re.search(r'\b(?:public|protected|private|final|synchronized|static|\s)+int\s+onCommand\s*\(\s*(?:@\w+\s+)?(?:final\s+)?String\s+(\w+)\s*\)', content)
    if not on_command_match:
        on_command_match = re.search(r'\bint\s+onCommand\s*\(\s*(?:@\w+\s+)?(?:final\s+)?String\s+(\w+)\s*\)', content)
    cmd_var_name = None
    if on_command_match:
        cmd_var_name = on_command_match.group(1)
        start_idx = on_command_match.end()
    else:
        run_match = re.search(r'\b(?:public|protected|private|final|synchronized|static|\s)+(?:int|void)\s+run\s*\(\s*String\s*\[\s*\]\s*(\w+)\s*\)', content)
        if run_match:
            start_idx = run_match.end()
            op_match = re.search(r'\bString\s+(\w+)\s*=\s*(?:nextArg|getNextArg)\s*\(\s*\)', content[start_idx:])
            if op_match:
                cmd_var_name = op_match.group(1)
            else:
                cmd_var_name = "cmd"
        else:
            raise ValueError("Could not find onCommand or run method in " + file_path)

    while start_idx < len(content) and content[start_idx] != '{':
        start_idx += 1

    if start_idx >= len(content):
        raise ValueError("Could not find opening brace for onCommand or run")

    body_chars = []
    brace_count = 1
    idx = start_idx + 1
    while idx < len(content) and brace_count > 0:
        char = content[idx]
        if char == '{':
            brace_count += 1
        elif char == '}':
            brace_count -= 1
        if brace_count > 0:
            body_chars.append(char)
        idx += 1

    on_command_body = "".join(body_chars)

    verb_to_cmd = {}
    matches_v1 = re.findall(r'"([^"]+)"\s*\.(?:equalsIgnoreCase|equals)\s*\([^)]+\)[^;]{0,500}?=\s*(?:[\w.]+\.)?([A-Z][A-Z0-9_]+)\b', content)
    for cmd_str, verb_name in matches_v1:
        verb_to_cmd[verb_name] = cmd_str
    matches_v2 = re.findall(r'\b\w+\s*\.(?:equalsIgnoreCase|equals)\s*\(\s*"([^"]+)"\s*\)[^;]{0,500}?=\s*(?:[\w.]+\.)?([A-Z][A-Z0-9_]+)\b', content)
    for cmd_str, verb_name in matches_v2:
        verb_to_cmd[verb_name] = cmd_str

    exclude_static_classes = [
        "String", "Integer", "Long", "Boolean", "Float", "Double", "Byte", "Short", "Character",
        "Math", "System", "SystemClock", "Log", "Slog", "Objects", "Arrays", "Collections", "UserHandle",
        "ActivityManager", "Binder", "Process", "Flags", "Build", "FastPrintWriter",
        "Bundle", "AttributionSource", "UserManager", "PrintWriter", "FileDescriptor",
        "TextUtils", "ViewConfiguration", "KeyEvent", "KeyCharacterMap", "InputDevice",
        "MotionEvent", "Pair", "List", "Map", "Set", "Optional", "Stream", "Iterables"
    ]

    def resolve_mappings_for_body(cmd_str, case_body):
        local_maps = []
        resolved = False
        clean_body = strip_comments(case_body)

        # 1. Instance variable calls: var_name.method(...)
        for var_name, class_name in candidate_fields.items():
            for service_call_match in re.finditer(r'\b' + re.escape(var_name) + r'\.(\w+)\s*\(', clean_body):
                method_name = service_call_match.group(1)
                pkg = ""
                params = []
                target_class_file = find_class_file(root_dir, file_path, class_name)
                if target_class_file:
                    pkg, params = parse_class_details(target_class_file, method_name, root_dir)
                mapping = {
                    "package": pkg,
                    "class": class_name,
                    "method": method_name,
                    "parameters": params
                }
                if mapping not in local_maps:
                    local_maps.append(mapping)
                    resolved = True

        # 2. Static class calls in case_body: ClassName.method(...)
        for static_match in re.finditer(r'\b([A-Z]\w+)\.(\w+)\s*\(', clean_body):
            c_name, m_name = static_match.group(1), static_match.group(2)
            if c_name not in exclude_static_classes:
                target_c = class_name_default if c_name in [class_name_default, "MyShellCommand"] else c_name
                target_m = m_name
                pkg = ""
                params = []
                target_class_file = find_class_file(root_dir, file_path, target_c)
                if target_class_file:
                    pkg, params = parse_class_details(target_class_file, target_m, root_dir)
                else:
                    if target_c == class_name_default:
                        pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
                        pkg = pkg_match.group(1) if pkg_match else ""
                mapping = {
                    "package": pkg,
                    "class": target_c,
                    "method": target_m,
                    "parameters": params
                }
                if mapping not in local_maps:
                    local_maps.append(mapping)
                    resolved = True

        # 3. Direct function calls: method(...)
        calls = re.findall(r'\b(\w+)\s*\(', clean_body)
        for call in calls:
            if call not in EXCLUDED_METHOD_CALLS:
                resolved_class, resolved_method = resolve_service_call(call)
                if resolved_class and resolved_method:
                    target_class = resolved_class
                    target_method = resolved_method
                else:
                    m_body = get_method_body_from_content(call)
                    static_in_m = None
                    if m_body:
                        clean_m_body = strip_comments(m_body)
                        for sm in re.finditer(r'\b([A-Z]\w+)\.(\w+)\s*\(', clean_m_body):
                            if sm.group(1) not in exclude_static_classes and sm.group(1) not in [class_name_default, "MyShellCommand"]:
                                static_in_m = (sm.group(1), sm.group(2))
                                break
                    if static_in_m:
                        target_class, target_method = static_in_m[0], static_in_m[1]
                    else:
                        target_class = class_name_default
                        target_method = call

                pkg = ""
                params = []
                target_class_file = find_class_file(root_dir, file_path, target_class)
                if target_class_file:
                    pkg, params = parse_class_details(target_class_file, target_method, root_dir)
                else:
                    if target_class == class_name_default:
                        pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
                        pkg = pkg_match.group(1) if pkg_match else ""
                mapping = {
                    "package": pkg,
                    "class": target_class,
                    "method": target_method,
                    "parameters": params
                }
                if mapping not in local_maps:
                    local_maps.append(mapping)
                    resolved = True

        if not resolved:
             pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
             pkg = pkg_match.group(1) if pkg_match else ""
             local_maps.append({
                 "package": pkg,
                 "class": class_name_default,
                 "method": "unknown",
                 "parameters": []
             })
        return local_maps

    def parse_switch_body(body, cmd_var_name):
        local_mappings = {}
        clean_body = strip_comments(body)
        matches = list(re.finditer(r'\bcase\s+("[^"]*"|[a-zA-Z_]\w*)\s*:', clean_body))
        if not matches:
            return local_mappings
        class DummyMatch:
            def __init__(self, pos):
                self._pos = pos
            def start(self): return self._pos
            def end(self): return self._pos
            def group(self, i): return "end"
        matches.append(DummyMatch(len(clean_body)))
        matches.sort(key=lambda x: x.start())
        for i in range(len(matches) - 1):
            match = matches[i]
            next_match = matches[i+1]
            if match.group(0) == "end":
                continue
            cmd_arg = match.group(1)
            cmd_str = cmd_arg.strip('"')
            if not cmd_str or cmd_str.startswith("-"):
                continue
            if cmd_str in constants:
                cmd_str = constants[cmd_str]
            if cmd_str in verb_to_cmd:
                cmd_str = verb_to_cmd[cmd_str]
            elif cmd_str.isupper():
                cmd_str = cmd_str.lower()
            case_body = clean_body[match.end() : next_match.start()]
            if cmd_str == "ime" and "getNextArg" in case_body:
                continue
            local_mappings[cmd_str] = resolve_mappings_for_body(cmd_str, case_body)
        return local_mappings

    def parse_ifelse_body(body, var_name):
        local_mappings = {}
        clean_body = strip_comments(body)
        patterns = [
            r'(?:if|else\s+if)\s*\(\s*"([^"]+)"\.(?:equals|equalsIgnoreCase)\s*\(\s*(\w+)\s*\)\s*\)',
            r'(?:if|else\s+if)\s*\(\s*(\w+)\.(?:equals|equalsIgnoreCase)\s*\(\s*"([^"]+)"\s*\)\s*\)',
            r'(?:if|else\s+if)\s*\(\s*(?:Objects|TextUtils)\.equals\s*\(\s*"([^"]+)"\s*,\s*(\w+)\s*\)\s*\)',
            r'(?:if|else\s+if)\s*\(\s*(?:Objects|TextUtils)\.equals\s*\(\s*(\w+)\s*,\s*"([^"]+)"\s*\)\s*\)',
        ]

        matches = []
        for p in patterns:
            for m in re.finditer(p, clean_body):
                cmd = m.group(1) if '"' in m.group(0).split('.')[0] or ('"' in m.group(0).split(',')[0] and ',' in m.group(0)) else m.group(2)
                matches.append((cmd, m.end(), m.start()))

        matches.sort(key=lambda x: x[2])

        if not matches:
            return local_mappings

        for i in range(len(matches)):
            cmd_str, end_pos, start_pos = matches[i]
            if not cmd_str or cmd_str.startswith("-"):
                continue
            if cmd_str in verb_to_cmd:
                cmd_str = verb_to_cmd[cmd_str]
            elif cmd_str.isupper():
                cmd_str = cmd_str.lower()
            next_start = matches[i+1][2] if i+1 < len(matches) else len(clean_body)

            idx = end_pos
            while idx < next_start and clean_body[idx] != '{' and clean_body[idx] != ';':
                idx += 1
            if idx >= next_start:
                continue

            if clean_body[idx] == ';':
                case_body = clean_body[end_pos:idx]
            else:
                brace_count = 1
                block_start = idx + 1
                idx = block_start
                while idx < len(clean_body) and brace_count > 0:
                    char = clean_body[idx]
                    if char == '{':
                        brace_count += 1
                    elif char == '}':
                        brace_count -= 1
                    idx += 1
                case_body = clean_body[block_start : idx - 1]

            if cmd_str.startswith("-") and ("getNextArg" in case_body or "getNextOption" in case_body):
                continue

            local_mappings[cmd_str] = resolve_mappings_for_body(cmd_str, case_body)
        return local_mappings

    def get_mappings(body, var_name):
        switch_match = re.search(r'\bswitch\s*\(([^)]+)\)', body)
        if switch_match:
            res = parse_switch_body(body, var_name)
            if res:
                return res
        return parse_ifelse_body(body, var_name)

    mappings = get_mappings(on_command_body, cmd_var_name)
    if not mappings:
        delegation_matches = re.findall(r'\b(\w+)\s*\([^)]*\b' + re.escape(cmd_var_name) + r'\b[^)]*\)', on_command_body)
        for delegated_method_name in delegation_matches:
            if delegated_method_name not in EXCLUDED_METHOD_CALLS:
                try:
                    delegated_body, delegated_cmd_var = get_method_body_and_cmd_var(content, delegated_method_name)
                    if delegated_body and delegated_cmd_var:
                          mappings = get_mappings(delegated_body, delegated_cmd_var)
                          if mappings:
                              break
                except Exception as e:
                     pass

    if not mappings:
        detected_commands = parse_commands_from_body(on_command_body, cmd_var_name, constants)
        if not detected_commands:
             delegation_matches = re.findall(r'\b(\w+)\s*\([^)]*\b' + re.escape(cmd_var_name) + r'\b[^)]*\)', on_command_body)
             for delegated_method_name in delegation_matches:
                 if delegated_method_name not in EXCLUDED_METHOD_CALLS:
                     try:
                         delegated_body, delegated_cmd_var = get_method_body_and_cmd_var(content, delegated_method_name)
                         if delegated_body and delegated_cmd_var:
                              detected_commands = parse_commands_from_body(delegated_body, delegated_cmd_var, constants)
                              if detected_commands:
                                  break
                     except Exception as e:
                          pass
        if detected_commands:
            class_name_default = os.path.basename(file_path).replace(".java", "")
            for cmd_str, handler_method in detected_commands:
                resolved_class, resolved_method = resolve_service_call(handler_method)
                target_class = resolved_class or class_name_default
                target_method = resolved_method or handler_method
                pkg = ""
                params = []
                target_class_file = find_class_file(root_dir, file_path, target_class)
                if target_class_file:
                    pkg, params = parse_class_details(target_class_file, target_method, root_dir)
                else:
                    if target_class == class_name_default:
                         pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
                         pkg = pkg_match.group(1) if pkg_match else ""
                if cmd_str not in mappings:
                    mappings[cmd_str] = []
                mapping = {
                    "package": pkg,
                    "class": target_class,
                    "method": target_method,
                    "parameters": params
                }
                if mapping not in mappings[cmd_str]:
                    mappings[cmd_str].append(mapping)
    if service_class_resolved:
        service_file = find_class_file(root_dir, file_path, service_class_resolved)
        if service_file and os.path.exists(service_file):
            with open(service_file, 'r', errors='ignore') as f:
                service_content = f.read()
            if re.search(r'\bpublic\s+void\s+dump\s*\(', service_content):
                pkg_match = re.search(r'package\s+([\w.]+)\s*;', service_content)
                pkg = pkg_match.group(1) if pkg_match else ""
                mappings["dumpsys"] = [{
                    "package": pkg,
                    "class": service_class_resolved,
                    "method": "dump",
                    "parameters": ["java.io.FileDescriptor", "java.io.PrintWriter", "java.lang.String[]"]
                }]
    return mappings, service_class_resolved

def parse_context_constants(root_dir):
    context_path = os.path.join(root_dir, "frameworks/base/core/java/android/content/Context.java")
    constants = {}
    if not os.path.exists(context_path):
        print(f"Warning: Context.java not found at {context_path}. Constant resolution might fail.", file=sys.stderr)
        return constants

    with open(context_path, 'r', errors='ignore') as f:
        content = f.read()

    matches = re.findall(r'public\s+static\s+final\s+(?:@\w+\s+)?String\s+(\w+_SERVICE)\s*=\s*"([^"]+)"\s*;', content)
    for name, val in matches:
        constants[name] = val
    return constants

def find_handler_files(root_dir):
    handler_files = []
    exclude_dirs = {"out", "prebuilts", "development", "cts", "sdk", "tools", "test", "tests", ".git", "test-apps"}
    search_dirs = ["frameworks", "packages", "system"]
    target_roots = [os.path.join(root_dir, d) for d in search_dirs if os.path.exists(os.path.join(root_dir, d))]
    if not target_roots:
        target_roots = [root_dir]

    for base in target_roots:
        for root, dirs, files in os.walk(base):
            dirs[:] = [d for d in dirs if d not in exclude_dirs and not d.endswith("test") and not d.endswith("tests")]
            for file in files:
                if file.endswith(".java") and (("Shell" in file) or file.endswith("Service.java") or file.endswith("Controller.java") or file.endswith("Manager.java") or file == "Bmgr.java"):
                    full_path = os.path.join(root, file)
                    try:
                        with open(full_path, 'r', errors='ignore') as f:
                            content = f.read()
                            if (re.search(r'\bextends\s+ShellCommand\b', content) or
                                re.search(r'\bextends\s+BasicShellCommandHandler\b', content) or
                                (file == "Bmgr.java" and re.search(r'\bpublic\s+void\s+run\s*\(', content))):
                                class_name = file.replace(".java", "")
                                if not re.search(r'\babstract\s+(?:public\s+)?class\s+' + re.escape(class_name) + r'\b', content) and not re.search(r'\binterface\s+' + re.escape(class_name) + r'\b', content):
                                    handler_files.append(full_path)
                    except Exception as e:
                        pass
    return handler_files

def get_service_name_heuristic(class_name):
    suffixes = ["ShellCommandController", "ShellCommand", "ShellCommandHandler", "CommandHandler", "Shell", "ShellCommandFacade"]
    name = class_name
    for suffix in suffixes:
        if name.endswith(suffix):
            name = name[:-len(suffix)]
            break
    s1 = re.sub('(.)([A-Z][a-z]+)', r'\1_\2', name)
    return re.sub('([a-z0-9])([A-Z])', r'\1_\2', s1).lower()

def resolve_service_name(handler_file_path, service_class, context_map, root_dir=None):
    if service_class in SERVICE_NAME_OVERRIDES:
        return SERVICE_NAME_OVERRIDES[service_class]

    class_name = os.path.basename(handler_file_path).replace(".java", "")
    if class_name in SERVICE_NAME_OVERRIDES:
        return SERVICE_NAME_OVERRIDES[class_name]

    if not service_class:
        return get_service_name_heuristic(class_name)

    handler_dir = os.path.dirname(handler_file_path)
    service_file_path = os.path.join(handler_dir, service_class + ".java")

    if not os.path.exists(service_file_path):
        target_root = root_dir or os.environ.get("ANDROID_BUILD_TOP") or os.getcwd()
        service_file_path = find_class_file(target_root, handler_file_path, service_class)
        if not service_file_path:
            return get_service_name_heuristic(service_class)

    with open(service_file_path, 'r', errors='ignore') as f:
        service_content = f.read()

    # 1. Try Context constants first (preferred for main services)
    match = re.search(r'publishBinderService\s*\(\s*Context\.(\w+_SERVICE)\b', service_content)
    if match:
        const_name = match.group(1)
        if const_name in context_map:
            return context_map[const_name]

    match = re.search(r'ServiceManager\.addService\s*\(\s*Context\.(\w+_SERVICE)\b', service_content)
    if match:
        const_name = match.group(1)
        if const_name in context_map:
            return context_map[const_name]

    # 2. Fallback to literal strings
    match = re.search(r'publishBinderService\s*\(\s*"([^"]+)"', service_content)
    if match:
        return match.group(1)

    match = re.search(r'ServiceManager\.addService\s*\(\s*"([^"]+)"', service_content)
    if match:
        return match.group(1)

    return get_service_name_heuristic(service_class)

def main():
    parser = argparse.ArgumentParser(description="Extract shell command to service API mappings.")
    parser.add_argument("--config", help="Path to JSON config file containing multiple services.")
    parser.add_argument("--root", help="Android build top directory (defaults to ANDROID_BUILD_TOP env or current dir).")
    parser.add_argument("service", nargs="?", help="Service name (only if running for single file).")
    parser.add_argument("file", nargs="?", help="Path to ShellCommand Java file (only if running for single file).")

    args = parser.parse_args()

    root_dir = args.root or os.environ.get("ANDROID_BUILD_TOP") or os.getcwd()

    context_map = parse_context_constants(root_dir)

    if args.config:
        if not os.path.exists(args.config):
            print(f"Config file not found: {args.config}", file=sys.stderr)
            sys.exit(1)

        with open(args.config, 'r') as f:
            config = json.load(f)

        consolidated_output = {}
        errors = 0
        for service_name, relative_path in config.items():
            full_path = os.path.join(root_dir, relative_path)
            try:
                mappings, _ = extract_mappings(full_path, root_dir)
                consolidated_output[service_name] = mappings
            except Exception as e:
                print(f"Error processing service '{service_name}' ({relative_path}): {e}", file=sys.stderr)
                errors += 1

        print(json.dumps(consolidated_output, indent=2))
        if errors > 0:
            sys.exit(1)

    elif args.service:
        if args.service == "setprop" or (args.file and (args.file in ["setprop", "SystemProperties"] or os.path.basename(args.file).replace(".java", "") == "SystemProperties")):
            try:
                mappings, _ = extract_mappings("setprop", root_dir)
                output = {
                    "setprop": mappings["setprop"] if "setprop" in mappings else mappings
                }
                print(json.dumps(output, indent=2))
            except Exception as e:
                print(f"Error: {e}", file=sys.stderr)
                sys.exit(1)
        elif args.service == "perfetto" or (args.file and (args.file in ["perfetto", "Trace"] or os.path.basename(args.file).replace(".java", "") == "Trace")):
            try:
                mappings, _ = extract_mappings("perfetto", root_dir)
                output = {
                    "perfetto": mappings["perfetto"]
                }
                print(json.dumps(output, indent=2))
            except Exception as e:
                print(f"Error: {e}", file=sys.stderr)
                sys.exit(1)
        elif args.service == "sensorservice" or (args.file and (args.file in ["sensorservice", "SensorService"] or os.path.basename(args.file).replace(".java", "") == "SensorService")):
            try:
                mappings, _ = extract_mappings("sensorservice", root_dir)
                output = {
                    "sensorservice": mappings["sensorservice"]
                }
                print(json.dumps(output, indent=2))
            except Exception as e:
                print(f"Error: {e}", file=sys.stderr)
                sys.exit(1)
        elif args.file:
            try:
                mappings, _ = extract_mappings(args.file, root_dir)
                output = {
                    args.service: mappings
                }
                print(json.dumps(output, indent=2))
            except Exception as e:
                print(f"Error: {e}", file=sys.stderr)
                sys.exit(1)
        else:
            print(f"Error: Single service mode requires both service and file arguments (unless service is 'setprop', 'perfetto', or 'sensorservice')", file=sys.stderr)
            sys.exit(1)
    else:
        # Default mode: Discover all handlers and resolve service names
        print("Discovering all ShellCommand handlers in " + root_dir + "...", file=sys.stderr)
        handler_files = find_handler_files(root_dir)
        print(f"Found {len(handler_files)} handlers. Extracting mappings...", file=sys.stderr)

        consolidated_output = {}
        for file_path in handler_files:
            rel_path = os.path.relpath(file_path, root_dir)
            try:
                mappings, service_class = extract_mappings(file_path, root_dir)
                if mappings:
                    service_name = resolve_service_name(file_path, service_class, context_map, root_dir)

                    # Handle potential duplicate service names (e.g. if two handlers map to same service name)
                    # We merge them
                    if service_name in consolidated_output:
                        for cmd, maps in mappings.items():
                            if cmd in consolidated_output[service_name]:
                                for m in maps:
                                    if m not in consolidated_output[service_name][cmd]:
                                        consolidated_output[service_name][cmd].append(m)
                            else:
                                consolidated_output[service_name][cmd] = maps
                    else:
                        consolidated_output[service_name] = mappings
            except Exception as e:
                print(f"Warning: Failed to process {rel_path}: {e}", file=sys.stderr)

        if "setprop" not in consolidated_output:
            try:
                setprop_map, _ = extract_mappings("setprop", root_dir)
                if "setprop" in setprop_map:
                    consolidated_output["setprop"] = setprop_map["setprop"]
            except Exception as e:
                pass
        if "perfetto" not in consolidated_output:
            try:
                perfetto_map, _ = extract_mappings("perfetto", root_dir)
                if "perfetto" in perfetto_map:
                    consolidated_output["perfetto"] = perfetto_map["perfetto"]
            except Exception as e:
                pass
        if "sensorservice" not in consolidated_output:
            try:
                sensor_map, _ = extract_mappings("sensorservice", root_dir)
                if "sensorservice" in sensor_map:
                    consolidated_output["sensorservice"] = sensor_map["sensorservice"]
            except Exception as e:
                pass
        if "settings" not in consolidated_output:
            try:
                settings_file = find_class_file(root_dir, "", "SettingsService")
                if settings_file:
                    settings_map, _ = extract_mappings(settings_file, root_dir)
                    if settings_map:
                        consolidated_output["settings"] = settings_map
            except Exception as e:
                pass
        if "device_config" not in consolidated_output:
            try:
                dc_file = find_class_file(root_dir, "", "DeviceConfigService")
                if dc_file:
                    dc_map, _ = extract_mappings(dc_file, root_dir)
                    if dc_map:
                        consolidated_output["device_config"] = dc_map
            except Exception as e:
                pass
        if "ime" not in consolidated_output:
            try:
                ime_file = find_class_file(root_dir, "", "ImeShellCommandController")
                if ime_file:
                    ime_map, _ = extract_mappings(ime_file, root_dir)
                    if ime_map:
                        consolidated_output["ime"] = ime_map
            except Exception as e:
                pass
        if "input" not in consolidated_output:
            try:
                input_file = find_class_file(root_dir, "", "InputShellCommand")
                if input_file:
                    input_map, _ = extract_mappings(input_file, root_dir)
                    if input_map:
                        consolidated_output["input"] = input_map
            except Exception as e:
                pass

        print(json.dumps(consolidated_output, indent=2))

if __name__ == "__main__":
    main()

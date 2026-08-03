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
    "DeviceConfigService": "device_config"
}

SETPROP_MAPPINGS = {
    "setprop": [{
        "package": "android.os",
        "class": "SystemProperties",
        "method": "set",
        "parameters": ["java.lang.String", "java.lang.String"]
    }]
}

SETTINGS_MAPPINGS = {
    "get": [{
        "package": "com.android.providers.settings",
        "class": "SettingsService",
        "method": "getForUser",
        "parameters": ["android.content.IContentProvider", "int", "int", "java.lang.String", "java.lang.String"]
    }],
    "put": [{
        "package": "com.android.providers.settings",
        "class": "SettingsService",
        "method": "putForUser",
        "parameters": ["android.content.IContentProvider", "int", "int", "java.lang.String", "java.lang.String", "java.lang.String", "java.lang.String", "boolean", "boolean"]
    }],
    "delete": [{
        "package": "com.android.providers.settings",
        "class": "SettingsService",
        "method": "deleteForUser",
        "parameters": ["android.content.IContentProvider", "int", "int", "java.lang.String", "java.lang.String"]
    }],
    "list": [{
        "package": "com.android.providers.settings",
        "class": "SettingsService",
        "method": "listForUser",
        "parameters": ["android.content.IContentProvider", "int", "java.lang.String"]
    }],
    "reset": [{
        "package": "com.android.providers.settings",
        "class": "SettingsService",
        "method": "resetForUser",
        "parameters": ["android.content.IContentProvider", "int", "int", "java.lang.String", "java.lang.String"]
    }]
}

DEVICE_CONFIG_MAPPINGS = {
    "get": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "getProperty",
        "parameters": ["java.lang.String", "java.lang.String"]
    }],
    "put": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "setProperty",
        "parameters": ["java.lang.String", "java.lang.String", "java.lang.String", "boolean"]
    }],
    "override": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "setLocalOverride",
        "parameters": ["java.lang.String", "java.lang.String", "java.lang.String"]
    }],
    "clear_override": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "clearLocalOverride",
        "parameters": ["java.lang.String", "java.lang.String"]
    }],
    "delete": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "deleteProperty",
        "parameters": ["java.lang.String", "java.lang.String"]
    }],
    "list": [{
        "package": "com.android.providers.settings",
        "class": "DeviceConfigService",
        "method": "listAll",
        "parameters": ["android.content.IContentProvider"]
    }],
    "list_namespaces": [{
        "package": "com.android.providers.settings",
        "class": "DeviceConfigService",
        "method": "listNamespaces",
        "parameters": ["android.content.IContentProvider"]
    }],
    "list_local_overrides": [{
        "package": "com.android.providers.settings",
        "class": "DeviceConfigService",
        "method": "listLocalOverrides",
        "parameters": ["android.content.IContentProvider"]
    }],
    "reset": [{
        "package": "com.android.providers.settings",
        "class": "DeviceConfigService",
        "method": "resetForUser",
        "parameters": ["android.content.IContentProvider", "int", "int", "java.lang.String", "java.lang.String"]
    }],
    "set_sync_disabled_for_tests": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "setSyncDisabledMode",
        "parameters": ["int"]
    }],
    "get_sync_disabled_for_tests": [{
        "package": "android.provider",
        "class": "DeviceConfig",
        "method": "getSyncDisabledMode",
        "parameters": []
    }]
}

def find_class_file(root_dir, current_file_path, class_name):
    # 1. Same directory
    current_dir = os.path.dirname(current_file_path)
    path = os.path.join(current_dir, class_name + ".java")
    if os.path.exists(path):
        return path

    # 2. Parse imports in current file to find fully qualified name
    with open(current_file_path, 'r', errors='ignore') as f:
        content = f.read()

    # Look for explicit import: import a.b.ClassName;
    import_match = re.search(r'import\s+(?:static\s+)?([\w.]+)\.' + class_name + r'\s*;', content)
    if import_match:
        fqn = import_match.group(1) + "." + class_name
        common_roots = [
            "frameworks/base/core/java",
            "frameworks/base/services/core/java",
            "frameworks/base/services/devicepolicy/java",
            "frameworks/base/services/usage/java",
        ]
        for root in common_roots:
            for ext in [".java", ".aidl"]:
                full_path = os.path.join(root_dir, root, fqn.replace(".", "/") + ext)
                if os.path.exists(full_path):
                    return full_path

    # 3. Walk parent directories (fallback heuristic)
    parent_dir = os.path.dirname(current_dir)
    for root, dirs, files in os.walk(parent_dir):
        if class_name + ".java" in files:
            return os.path.join(root, class_name + ".java")
        if class_name + ".aidl" in files:
             return os.path.join(root, class_name + ".aidl")

    # 4. Search globally in frameworks/base and packages/modules as fallback
    for search_base in ["frameworks/base", "packages/modules"]:
        base_path = os.path.join(root_dir, search_base)
        if os.path.exists(base_path):
             for root, dirs, files in os.walk(base_path):
                 if class_name + ".java" in files:
                     return os.path.join(root, class_name + ".java")
                 if class_name + ".aidl" in files:
                     return os.path.join(root, class_name + ".aidl")
    return None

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
    with open(file_path, 'r', errors='ignore') as f:
        content = f.read()

    pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
    package = pkg_match.group(1) if pkg_match else ""

    imports = []
    import_matches = re.findall(r'import\s+(?:static\s+)?([\w.*]+)\s*;', content)
    for imp in import_matches:
        imports.append(imp)

    idx = 0
    while True:
        match_idx = content.find(target_method + "(", idx)
        if match_idx == -1:
            break

        end_idx = content.find(")", match_idx)
        if end_idx != -1:
            params_str = content[match_idx + len(target_method) + 1 : end_idx]
            after_params = content[end_idx+1:end_idx+100].strip()
            pre_content = content[max(0, match_idx-10):match_idx]
            is_call = False
            if pre_content.strip().endswith(".") or "new " in pre_content:
                 is_call = True

            if not is_call and (after_params.startswith("{") or after_params.startswith("throws") or after_params.startswith(";") or "implements" in after_params or "extends" in after_params):
                 resolved_params = parse_parameters(params_str, package, imports, file_path, root_dir)
                 return package, resolved_params
        idx = match_idx + 1

    return package, []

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
    if_equals = re.findall(r'if\s*\(\s*' + cmd_var_name + r'\.equals\(\s*(\w+|"[^"]+")\s*\)\s*\)\s*\{\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_rev = re.findall(r'if\s*\(\s*(\w+|"[^"]+")\.equals\(\s*' + cmd_var_name + r'\s*\)\s*\)\s*\{\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_rev:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_nobrace = re.findall(r'if\s*\(\s*' + cmd_var_name + r'\.equals\(\s*(\w+|"[^"]+")\s*\)\s*\)\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_nobrace:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    if_equals_rev_nobrace = re.findall(r'if\s*\(\s*(\w+|"[^"]+")\.equals\(\s*' + cmd_var_name + r'\s*\)\s*\)\s*return\s+(\w+)\s*\(', body)
    for cmd_arg, handler in if_equals_rev_nobrace:
        cmd_str = cmd_arg.strip('"')
        if cmd_str in constants:
            cmd_str = constants[cmd_str]
        detected_commands.append((cmd_str, handler))
    return detected_commands

def get_method_body_and_cmd_var(content, method_name):
    pattern = r'(?:private|protected|public|final|synchronized|static|\s)+\s+[\w<>]+\s+' + method_name + r'\s*\(([^)]*)\)'
    for match in re.finditer(pattern, content):
        params_list = match.group(1)
        cmd_var_name = None
        params = params_list.split(",")
        for param in params:
            param = param.strip()
            param_match = re.match(r'(?:@\w+\s+)?(?:final\s+)?String\s+(\w+)', param)
            if param_match:
                cmd_var_name = param_match.group(1)
                break
        if cmd_var_name:
            start_idx = match.end()
            while start_idx < len(content) and content[start_idx] != '{':
                start_idx += 1
            if start_idx >= len(content):
                continue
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
            return "".join(body_chars), cmd_var_name
    return None, None

def extract_mappings(file_path, root_dir):
    class_name_default = os.path.basename(file_path).replace(".java", "")
    if file_path in ["setprop", "SystemProperties"] or class_name_default == "SystemProperties":
        return SETPROP_MAPPINGS, "SystemProperties"
    if class_name_default == "SettingsService":
        return SETTINGS_MAPPINGS, "SettingsService"
    if class_name_default == "DeviceConfigService":
        return DEVICE_CONFIG_MAPPINGS, "DeviceConfigService"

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
    fields = re.findall(r'(?:private|public|protected|static|final|\s)+(\w+)\s+(\w+)\s*(?:=.*?)?;', content)
    candidate_fields = {}

    exclude_types = [
        "String", "int", "boolean", "long", "float", "double", "char", "byte", "short",
        "Integer", "Long", "Float", "Double", "Boolean", "Character", "Byte", "Short",
        "PrintWriter", "ShellCallback", "ResultReceiver", "FileDescriptor", "LogUtil", "Path", "File", "Context", "IBinder",
        "List", "Map", "Set", "ArrayList", "HashMap", "HashSet", "SparseArray", "ArrayMap", "IntArray", "Pair",
        "Object", "Class", "Thread", "Executor", "BiConsumer", "Runnable",
        "Duration", "Injector", "NotificationHelper", "HandoffControllerCache",
        "return", "throw", "Shell", "BinderService", "LocalService", "Lifecycle"
    ]

    for f_type, f_name in fields:
        if f_type not in exclude_types and not f_type.endswith("Internal") and not f_type.endswith("LocalService"):
             candidate_fields[f_name] = f_type
    if not candidate_fields:
        class_name = os.path.basename(file_path).replace(".java", "")
        cons_match = re.search(r'public\s+' + class_name + r'\s*\((.*?)\)', content)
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
                        assign_match = re.search(r'(\w+)\s*=\s*' + arg_name, content)
                        if assign_match:
                            candidate_fields[assign_match.group(1)] = arg_type

    service_class_resolved = None
    # Pass 0: Filename heuristic
    class_name_from_file = os.path.basename(file_path).replace(".java", "")
    service_name_candidate = class_name_from_file
    suffixes = ["ShellCommand", "ShellCommandHandler", "CommandHandler", "Shell", "ShellCommandFacade"]
    for suffix in suffixes:
        if service_name_candidate.endswith(suffix):
            service_name_candidate = service_name_candidate[:-len(suffix)]
            break
    if not (service_name_candidate.endswith("Service") or
            service_name_candidate.endswith("Controller") or
            service_name_candidate.endswith("Manager")):
        # Try appending Service
        parent_dir = os.path.dirname(file_path)
        if os.path.exists(os.path.join(parent_dir, service_name_candidate + "Service.java")):
            service_name_candidate = service_name_candidate + "Service"
        else:
            # Search for it in parent dirs
            for root, dirs, files in os.walk(os.path.dirname(parent_dir)):
                if service_name_candidate + "Service.java" in files:
                    service_name_candidate = service_name_candidate + "Service"
                    break

    if (service_name_candidate.endswith("Service") or
        service_name_candidate.endswith("Controller") or
        service_name_candidate.endswith("Manager") or
        "I" + service_name_candidate in SERVICE_NAME_OVERRIDES or
        service_name_candidate in SERVICE_NAME_OVERRIDES):
        service_class_resolved = service_name_candidate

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

    def resolve_service_call(method_name, visited=None):
        if visited is None:
            visited = set()
        if method_name in visited:
            return None, None
        visited.add(method_name)

        def_pattern = r'\b' + method_name + r'\s*\([^)]*\)\s*(?:throws\s+[\w.,\s]+)?\s*\{'
        def_match = re.search(def_pattern, content)
        if not def_match:
            return None, None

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
        handler_body = "".join(h_body_chars)

        for var_name, class_name in candidate_fields.items():
            service_call_match = re.search(r'\b' + var_name + r'\.(\w+)\s*\(', handler_body)
            if service_call_match:
                return class_name, service_call_match.group(1)

        return None, None

    # 3. Extract onCommand method body
    on_command_match = re.search(r'public\s+(?:final\s+)?int\s+onCommand\s*\(\s*(?:@\w+\s+)?(?:final\s+)?String\s+(\w+)\s*\)', content)
    if not on_command_match:
        raise ValueError("Could not find onCommand method in " + file_path)

    cmd_var_name = on_command_match.group(1)
    start_idx = on_command_match.end()

    while start_idx < len(content) and content[start_idx] != '{':
        start_idx += 1

    if start_idx >= len(content):
        raise ValueError("Could not find opening brace for onCommand")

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



    def parse_switch_body(body, cmd_var_name):
        local_mappings = {}
        matches = list(re.finditer(r'\bcase\s+("[^"]+"|[a-zA-Z_]\w*)\s*:', body))
        if not matches:
            return local_mappings
        class DummyMatch:
            def __init__(self, pos):
                self._pos = pos
            def start(self): return self._pos
            def end(self): return self._pos
            def group(self, i): return "end"
        matches.append(DummyMatch(len(body)))
        matches.sort(key=lambda x: x.start())
        for i in range(len(matches) - 1):
            match = matches[i]
            next_match = matches[i+1]
            if match.group(0) == "end":
                continue
            cmd_arg = match.group(1)
            cmd_str = cmd_arg.strip('"')
            if cmd_str in constants:
                cmd_str = constants[cmd_str]
            case_body = body[match.end() : next_match.start()]
            local_mappings[cmd_str] = []
            resolved = False
            for var_name, class_name in candidate_fields.items():
                for service_call_match in re.finditer(r'\b' + var_name + r'\.(\w+)\s*\(', case_body):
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
                    if mapping not in local_mappings[cmd_str]:
                        local_mappings[cmd_str].append(mapping)
                        resolved = True
            calls = re.findall(r'\b(\w+)\s*\(', case_body)
            for call in calls:
                if call not in ["if", "while", "switch", "catch", "for", "super", "this", "synchronized", "parseInt", "equals", "println", "print", "checkRootPermission", "getNextArgRequired", "getNextOption", "getOutPrintWriter", "getErrPrintWriter"]:
                    def_pattern = r'\b' + call + r'\s*\([^)]*\)\s*(?:throws\s+[\w.,\s]+)?\s*\{'
                    if re.search(def_pattern, content):
                         resolved_class, resolved_method = resolve_service_call(call)
                         target_class = resolved_class or class_name_default
                         target_method = resolved_method or call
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
                         if mapping not in local_mappings[cmd_str]:
                             local_mappings[cmd_str].append(mapping)
                             resolved = True
            if not resolved:
                 pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
                 pkg = pkg_match.group(1) if pkg_match else ""
                 local_mappings[cmd_str].append({
                     "package": pkg,
                     "class": class_name_default,
                     "method": "unknown",
                     "parameters": []
                 })
        return local_mappings

    def parse_ifelse_body(body, var_name):
        local_mappings = {}
        pattern1 = r'if\s*\(\s*"([^"]+)"\.equals\(\s*' + var_name + r'\s*\)\s*\)'
        pattern2 = r'if\s*\(\s*' + var_name + r'\.equals\(\s*"([^"]+)"\s*\)\s*\)'

        matches = []
        for m in re.finditer(pattern1, body):
            matches.append((m.group(1), m.end(), m.start()))
        for m in re.finditer(pattern2, body):
            matches.append((m.group(1), m.end(), m.start()))

        matches.sort(key=lambda x: x[2])

        if not matches:
            return local_mappings

        for i in range(len(matches)):
            cmd_str, end_pos, start_pos = matches[i]
            next_start = matches[i+1][2] if i+1 < len(matches) else len(body)

            idx = end_pos
            while idx < next_start and body[idx] != '{' and body[idx] != ';':
                idx += 1
            if idx >= next_start:
                continue

            if body[idx] == ';':
                case_body = body[end_pos:idx]
            else:
                brace_count = 1
                block_start = idx + 1
                idx = block_start
                while idx < len(body) and brace_count > 0:
                    char = body[idx]
                    if char == '{':
                        brace_count += 1
                    elif char == '}':
                        brace_count -= 1
                    idx += 1
                case_body = body[block_start : idx - 1]

            local_mappings[cmd_str] = []
            resolved = False
            for var_name_field, class_name in candidate_fields.items():
                for service_call_match in re.finditer(r'\b' + var_name_field + r'\.(\w+)\s*\(', case_body):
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
                    if mapping not in local_mappings[cmd_str]:
                        local_mappings[cmd_str].append(mapping)
                        resolved = True

            calls = re.findall(r'\b(\w+)\s*\(', case_body)
            for call in calls:
                if call not in ["if", "while", "switch", "catch", "for", "super", "this", "synchronized", "parseInt", "equals", "println", "print", "checkRootPermission", "getNextArgRequired", "getNextOption", "getOutPrintWriter", "getErrPrintWriter", "enforceCallingOrSelfPermission", "getContext"]:
                    def_pattern = r'\b' + call + r'\s*\([^)]*\)\s*(?:throws\s+[\w.,\s]+)?\s*\{'
                    if re.search(def_pattern, content):
                         resolved_class, resolved_method = resolve_service_call(call)
                         target_class = resolved_class or class_name_default
                         target_method = resolved_method or call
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
                         if mapping not in local_mappings[cmd_str]:
                             local_mappings[cmd_str].append(mapping)
                             resolved = True
            if not resolved:
                 pkg_match = re.search(r'package\s+([\w.]+)\s*;', content)
                 pkg = pkg_match.group(1) if pkg_match else ""
                 local_mappings[cmd_str].append({
                     "package": pkg,
                     "class": class_name_default,
                     "method": "unknown",
                     "parameters": []
                 })
        return local_mappings

    def get_mappings(body, var_name):
        has_switch = re.search(r'\bswitch\s*\(\s*' + var_name + r'\b', body)
        if has_switch:
            return parse_switch_body(body, var_name)
        else:
            return parse_ifelse_body(body, var_name)

    mappings = get_mappings(on_command_body, cmd_var_name)
    if not mappings:
        delegation_matches = re.findall(r'\b(\w+)\s*\([^)]*\b' + cmd_var_name + r'\b[^)]*\)', on_command_body)
        for delegated_method_name in delegation_matches:
            if delegated_method_name not in ["if", "while", "switch", "for", "synchronized", "catch", "equals", "println", "print", "checkRootPermission"]:
                try:
                    delegated_body, delegated_cmd_var = get_method_body_and_cmd_var(content, delegated_method_name)
                    if delegated_body and delegated_cmd_var:
                          mappings = get_mappings(delegated_body, delegated_cmd_var)
                          if mappings:
                              break
                except Exception as e:
                     print(f"Warning: Failed to parse delegated method {delegated_method_name} in {file_path}: {e}", file=sys.stderr)

    if not mappings:
        detected_commands = parse_commands_from_body(on_command_body, cmd_var_name, constants)
        if not detected_commands:
             delegation_matches = re.findall(r'\b(\w+)\s*\([^)]*\b' + cmd_var_name + r'\b[^)]*\)', on_command_body)
             for delegated_method_name in delegation_matches:
                 if delegated_method_name not in ["if", "while", "switch", "for", "synchronized", "catch", "equals", "println", "print", "checkRootPermission"]:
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
    exclude_dirs = ["out", "prebuilts", "development", "cts", "sdk", "tools", "test", "tests", ".git"]
    for root, dirs, files in os.walk(root_dir):
        dirs[:] = [d for d in dirs if d not in exclude_dirs and not d.endswith("test") and not d.endswith("tests")]
        for file in files:
            if file.endswith(".java") and (("Shell" in file) or file.endswith("Service.java") or file.endswith("Controller.java") or file.endswith("Manager.java")):
                full_path = os.path.join(root, file)
                try:
                    with open(full_path, 'r', errors='ignore') as f:
                        content = f.read()
                        if re.search(r'\bextends\s+ShellCommand\b', content) or re.search(r'\bextends\s+BasicShellCommandHandler\b', content):
                            class_name = file.replace(".java", "")
                            if not re.search(r'\babstract\s+(?:public\s+)?class\s+' + class_name + r'\b', content) and not re.search(r'\binterface\s+' + class_name + r'\b', content):
                                handler_files.append(full_path)
                except Exception as e:
                    pass
    return handler_files

def get_service_name_heuristic(class_name):
    suffixes = ["ShellCommand", "ShellCommandHandler", "CommandHandler", "Shell", "ShellCommandFacade"]
    name = class_name
    for suffix in suffixes:
        if name.endswith(suffix):
            name = name[:-len(suffix)]
            break
    s1 = re.sub('(.)([A-Z][a-z]+)', r'\1_\2', name)
    return re.sub('([a-z0-9])([A-Z])', r'\1_\2', s1).lower()

def resolve_service_name(handler_file_path, service_class, context_map):
    if service_class in SERVICE_NAME_OVERRIDES:
        return SERVICE_NAME_OVERRIDES[service_class]

    if not service_class:
        return get_service_name_heuristic(os.path.basename(handler_file_path).replace(".java", ""))

    handler_dir = os.path.dirname(handler_file_path)
    service_file_path = os.path.join(handler_dir, service_class + ".java")

    if not os.path.exists(service_file_path):
        parent_dir = os.path.dirname(handler_dir)
        found = False
        for root, dirs, files in os.walk(parent_dir):
             if service_class + ".java" in files:
                 service_file_path = os.path.join(root, service_class + ".java")
                 found = True
                 break
        if not found:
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
        if args.service == "setprop":
            output = {
                "setprop": SETPROP_MAPPINGS
            }
            print(json.dumps(output, indent=2))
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
            print(f"Error: Single service mode requires both service and file arguments (unless service is 'setprop')", file=sys.stderr)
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
                    service_name = resolve_service_name(file_path, service_class, context_map)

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

        if "settings" not in consolidated_output:
            consolidated_output["settings"] = SETTINGS_MAPPINGS

        if "device_config" not in consolidated_output:
            consolidated_output["device_config"] = DEVICE_CONFIG_MAPPINGS

        if "setprop" not in consolidated_output:
            consolidated_output["setprop"] = SETPROP_MAPPINGS

        print(json.dumps(consolidated_output, indent=2))

if __name__ == "__main__":
    main()

"""Validate an additive server-list import before committing any configuration."""
import copy

SERVER_FIELDS = ("name", "host", "port", "user", "disk_path", "key", "password", "passphrase")


def prepare_server_import(existing, payload):
    raw = payload.get("servers") if isinstance(payload, dict) else None
    if not isinstance(raw, list) or not raw or len(raw) > 1000:
        raise ValueError("请选择包含 servers 列表的配置文件（1～1000 台）")
    names = {str(s.get("name", "")) for s in existing if isinstance(s, dict)}
    endpoints = {(str(s.get("host", "")).strip().lower(), int(s.get("port", 22) or 22), str(s.get("user", "root")))
                 for s in existing if isinstance(s, dict)}
    added, skipped = [], 0
    for position, item in enumerate(raw, 1):
        if not isinstance(item, dict):
            raise ValueError(f"第 {position} 项不是服务器配置")
        if any(key in item and not isinstance(item[key], str) for key in SERVER_FIELDS if key != "port"):
            raise ValueError(f"第 {position} 项的字段格式不正确")
        try:
            for key in SERVER_FIELDS:
                if isinstance(item.get(key), str):
                    item[key].encode("utf-8")
        except UnicodeEncodeError:
            raise ValueError(f"第 {position} 项包含无法保存的字符") from None
        key_path = item.get("key", "").strip()
        if key_path.replace(chr(92), "/").startswith("//"):
            raise ValueError(f"第 {position} 项的私钥必须是本机文件，不能使用网络共享或设备路径")
        name = item.get("name", "").strip()
        host = item.get("host", "").strip()
        user = item.get("user", "root").strip()
        value = item.get("port", 22)
        if isinstance(value, bool) or not (isinstance(value, int) or isinstance(value, str) and value.isdigit()):
            raise ValueError(f"第 {position} 项的端口格式不正确")
        port = int(value)
        if not name or not host or not user or not 1 <= port <= 65535:
            raise ValueError(f"第 {position} 项的名称、地址、用户或端口无效")
        endpoint = (host.lower(), port, user)
        if endpoint in endpoints:
            skipped += 1
            continue
        base, counter = name, 2
        while name in names:
            name = f"{base} ({counter})"
            counter += 1
        server = {key: copy.deepcopy(item[key]) for key in SERVER_FIELDS if key in item}
        server.update(name=name, host=host, port=port, user=user,
                      disk_path=item.get("disk_path", ".").strip() or ".")
        added.append(server)
        names.add(name)
        endpoints.add(endpoint)
    return added, skipped

import json
import pytest
from proxy import is_route_allowed, validate_create_payload


def _valid_payload() -> dict:
    return {
        "Image": "devforge-sandbox-java21:1.0.0",
        "User": "10001:10001",
        "HostConfig": {
            "Privileged": False,
            "ReadonlyRootfs": True,
            "CapDrop": ["ALL"],
            "SecurityOpt": ["no-new-privileges:true"],
            "NetworkMode": "none",
            "Mounts": [
                {
                    "Type": "volume",
                    "Source": "devforgeai_devforge_workspaces",
                    "Target": "/workspace",
                    "VolumeOptions": {"Subpath": "repos/123"},
                },
                {
                    "Type": "tmpfs",
                    "Target": "/tmp",
                },
            ],
        },
    }


def test_route_allowlist():
    assert is_route_allowed("GET", "/_ping")[0] is True
    assert is_route_allowed("GET", "/v1.52/containers/abc/json")[0] is True
    assert is_route_allowed("POST", "/v1.52/containers/create")[0] is True
    assert is_route_allowed("POST", "/v1.52/containers/abc/start")[0] is True
    assert is_route_allowed("POST", "/v1.52/containers/abc/attach?stream=1")[0] is True
    assert is_route_allowed("POST", "/v1.52/containers/abc/wait")[0] is True
    assert is_route_allowed("DELETE", "/v1.52/containers/abc")[0] is True

    assert is_route_allowed("POST", "/v1.52/containers/abc/exec")[0] is False
    assert is_route_allowed("POST", "/v1.52/build")[0] is False
    assert is_route_allowed("GET", "/v1.52/images/json")[0] is False
    assert is_route_allowed("POST", "/v1.52/volumes/create")[0] is False
    assert is_route_allowed("POST", "/v1.52/networks/create")[0] is False


def test_payload_blocks_privileged_binds_host_net_and_root():
    valid = _valid_payload()
    assert validate_create_payload(json.dumps(valid).encode())[0] is True

    for mutator in [
        lambda p: p["HostConfig"].__setitem__("Privileged", True),
        lambda p: p["HostConfig"].__setitem__("Binds", ["/:/host"]),
        lambda p: p["HostConfig"].__setitem__("NetworkMode", "host"),
        lambda p: p["HostConfig"].__setitem__("PidMode", "host"),
        lambda p: p["HostConfig"].__setitem__("CapAdd", ["SYS_ADMIN"]),
        lambda p: p["HostConfig"].__setitem__("CapDrop", []),
        lambda p: p["HostConfig"].__setitem__("ReadonlyRootfs", False),
        lambda p: p["HostConfig"].__setitem__("SecurityOpt", []),
        lambda p: p.__setitem__("User", "0:0"),
        lambda p: p.__setitem__("Image", "ubuntu:latest"),
        lambda p: p["HostConfig"]["Mounts"].append({"Type": "bind", "Source": "/", "Target": "/mnt"}),
        lambda p: p["HostConfig"]["Mounts"].__setitem__(0, {"Type": "volume", "Source": "evil_vol", "Target": "/workspace"}),
        lambda p: p["HostConfig"].__setitem__("Runtime", "custom_evil"),
    ]:
        bad = _valid_payload()
        mutator(bad)
        ok, reason = validate_create_payload(json.dumps(bad).encode())
        assert ok is False, f"Expected block but allowed ({reason})"

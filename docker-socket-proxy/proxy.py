"""Filtering Docker Engine HTTP proxy for DevForge AI (SEC-101..SEC-103).

Listens on TCP 0.0.0.0:2375 inside an isolated Docker network and forwards only
allowlisted Docker Engine API operations over /var/run/docker.sock while
inspecting container creation payloads to enforce non-root, read-only,
cap-dropped, non-privileged, bind-free sandbox policies.
"""

from __future__ import annotations

import asyncio
import json
import os
import re
import sys
from typing import Any

DOCKER_SOCK = os.environ.get("DOCKER_SOCKET_PATH", "/var/run/docker.sock")
LISTEN_HOST = os.environ.get("PROXY_HOST", "0.0.0.0")
LISTEN_PORT = int(os.environ.get("PROXY_PORT", "2375"))

ALLOWED_IMAGES = {
    x.strip()
    for x in os.environ.get(
        "DEVFORGE_ALLOWED_IMAGES",
        "devforge-sandbox-java21:1.0.0,devforge-sandbox-python312:1.0.0",
    ).split(",")
    if x.strip()
}

ALLOWED_VOLUMES = {
    x.strip()
    for x in os.environ.get(
        "DEVFORGE_ALLOWED_VOLUMES",
        "devforgeai_devforge_workspaces,devforgeai_devforge_m2_cache,devforge_workspaces,devforge_m2_cache",
    ).split(",")
    if x.strip()
}

ALLOWED_RUNTIMES = {"", "runc", "runsc", "kata"}
ALLOWED_NET_MODES = {"none", "bridge"}
ALLOWED_MOUNT_TARGETS = {"/workspace", "/home/devforge/.m2/repository"}

_VERSION_PREFIX = re.compile(r"^/v[0-9]+\.[0-9]+")
_CONTAINER_ID = r"[A-Za-z0-9_.-]{1,128}"
_ALLOWED_ROUTES: list[tuple[str, re.Pattern[str]]] = [
    ("GET", re.compile(r"^/_ping$")),
    ("HEAD", re.compile(r"^/_ping$")),
    ("GET", re.compile(r"^/version$")),
    ("POST", re.compile(r"^/containers/create$")),
    ("POST", re.compile(rf"^/containers/{_CONTAINER_ID}/start$")),
    ("POST", re.compile(rf"^/containers/{_CONTAINER_ID}/wait$")),
    ("POST", re.compile(rf"^/containers/{_CONTAINER_ID}/attach$")),
    ("GET", re.compile(rf"^/containers/{_CONTAINER_ID}/json$")),
    ("GET", re.compile(rf"^/containers/{_CONTAINER_ID}/logs$")),
    ("DELETE", re.compile(rf"^/containers/{_CONTAINER_ID}$")),
]


def normalize_docker_path(raw_target: str) -> str:
    path = raw_target.split("?", 1)[0]
    path = _VERSION_PREFIX.sub("", path, count=1)
    if not path.startswith("/"):
        path = "/" + path
    return path


def is_route_allowed(method: str, raw_target: str) -> tuple[bool, str]:
    path = normalize_docker_path(raw_target)
    upper_method = method.upper()
    for allowed_method, pattern in _ALLOWED_ROUTES:
        if upper_method == allowed_method and pattern.match(path):
            return True, path
    return False, path


def validate_create_payload(
    body: bytes,
    allowed_images: set[str] | None = None,
    allowed_volumes: set[str] | None = None,
) -> tuple[bool, str]:
    images = ALLOWED_IMAGES if allowed_images is None else allowed_images
    volumes = ALLOWED_VOLUMES if allowed_volumes is None else allowed_volumes

    try:
        payload: dict[str, Any] = json.loads(body.decode("utf-8"))
    except Exception as exc:
        return False, f"Invalid JSON payload: {exc}"

    if not isinstance(payload, dict):
        return False, "Payload must be a JSON object"

    image = str(payload.get("Image") or "").strip()
    if image not in images:
        return False, f"Disallowed sandbox image: {image!r}"

    user = str(payload.get("User") or "").strip()
    if not re.match(r"^[1-9][0-9]*(:[1-9][0-9]*)?$", user):
        return False, f"Non-root numeric User required (got {user!r})"

    hc = payload.get("HostConfig")
    if not isinstance(hc, dict):
        return False, "Missing HostConfig security block"

    if bool(hc.get("Privileged")):
        return False, "Privileged containers are prohibited"

    if hc.get("CapAdd"):
        return False, "Adding Linux capabilities (CapAdd) is prohibited"

    cap_drop = hc.get("CapDrop") or []
    if "ALL" not in cap_drop:
        return False, "CapDrop=['ALL'] is required"

    sec_opt = hc.get("SecurityOpt") or []
    if "no-new-privileges:true" not in sec_opt:
        return False, "SecurityOpt no-new-privileges:true is required"

    if not bool(hc.get("ReadonlyRootfs")):
        return False, "ReadonlyRootfs=true is required"

    net_mode = str(hc.get("NetworkMode") or "none").strip()
    if net_mode not in ALLOWED_NET_MODES:
        return False, f"Disallowed NetworkMode: {net_mode!r}"

    for ns_field in ("PidMode", "IpcMode", "UTSMode", "UsernsMode", "CgroupnsMode"):
        val = hc.get(ns_field)
        if val not in (None, "", "private"):
            return False, f"Host/shared namespace {ns_field}={val!r} is prohibited"

    runtime = str(hc.get("Runtime") or "").strip()
    if runtime not in ALLOWED_RUNTIMES:
        return False, f"Disallowed OCI runtime: {runtime!r}"

    if hc.get("Binds"):
        return False, "Direct host Binds are prohibited"

    if hc.get("Devices"):
        return False, "Host Devices passthrough is prohibited"

    if hc.get("ExtraHosts"):
        return False, "Custom ExtraHosts are prohibited"

    mounts = hc.get("Mounts") or []
    if not isinstance(mounts, list):
        return False, "Mounts must be a list"

    for m in mounts:
        if not isinstance(m, dict):
            return False, "Invalid mount specification"
        mtype = str(m.get("Type") or "").lower()
        target = str(m.get("Target") or "")
        if mtype == "tmpfs":
            continue
        if mtype != "volume":
            return False, f"Mount type {mtype!r} is prohibited (only allowlisted volume/tmpfs permitted)"
        source = str(m.get("Source") or "").strip()
        if source not in volumes:
            return False, f"Disallowed volume source: {source!r}"
        if target not in ALLOWED_MOUNT_TARGETS:
            return False, f"Disallowed volume target: {target!r}"
        subpath = ((m.get("VolumeOptions") or {}).get("Subpath")) or ""
        if subpath and (".." in subpath or subpath.startswith("/")):
            return False, f"Invalid volume subpath: {subpath!r}"

    return True, "ok"


async def read_http_message_headers(reader: asyncio.StreamReader) -> tuple[bytes, bytes]:
    buf = b""
    while b"\r\n\r\n" not in buf:
        chunk = await reader.readuntil(b"\r\n")
        buf += chunk
        if len(buf) > 65536:
            raise ValueError("HTTP header too large")
    head, rest = buf.split(b"\r\n\r\n", 1)
    return head, rest


def parse_headers(head_bytes: bytes) -> tuple[str, dict[str, str]]:
    lines = head_bytes.decode("latin1").split("\r\n")
    start_line = lines[0]
    headers: dict[str, str] = {}
    for line in lines[1:]:
        if ":" in line:
            k, v = line.split(":", 1)
            headers[k.strip().lower()] = v.strip()
    return start_line, headers


async def read_chunked_body(reader: asyncio.StreamReader, initial: bytes = b"") -> tuple[bytes, bytes]:
    raw_chunks = bytearray()
    buf = bytearray(initial)

    async def fill_until(marker: bytes) -> int:
        while True:
            idx = buf.find(marker)
            if idx != -1:
                return idx
            data = await reader.read(8192)
            if not data:
                raise EOFError("Unexpected EOF in chunked body")
            buf.extend(data)

    decoded = bytearray()
    while True:
        idx = await fill_until(b"\r\n")
        size_line = bytes(buf[:idx])
        raw_chunks.extend(size_line + b"\r\n")
        del buf[: idx + 2]
        size_hex = size_line.split(b";", 1)[0].strip()
        size = int(size_hex, 16)
        if size == 0:
            # Consume trailing CRLF (or trailers ending in CRLFCRLF)
            while len(buf) < 2:
                data = await reader.read(8192)
                if not data:
                    break
                buf.extend(data)
            if bytes(buf[:2]) == b"\r\n":
                raw_chunks.extend(b"\r\n")
                del buf[:2]
            else:
                t_idx = await fill_until(b"\r\n\r\n")
                trailer = bytes(buf[: t_idx + 4])
                raw_chunks.extend(trailer)
                del buf[: t_idx + 4]
            break
        need = size + 2
        while len(buf) < need:
            data = await reader.read(8192)
            if not data:
                raise EOFError("Unexpected EOF reading chunk data")
            buf.extend(data)
        decoded.extend(buf[:size])
        raw_chunks.extend(buf[:need])
        del buf[:need]
    return bytes(decoded), bytes(raw_chunks)


async def read_exact_with_initial(reader: asyncio.StreamReader, length: int, initial: bytes) -> bytes:
    out = bytearray(initial[:length])
    while len(out) < length:
        data = await reader.read(length - len(out))
        if not data:
            break
        out.extend(data)
    return bytes(out)


async def send_forbidden(writer: asyncio.StreamWriter, reason: str) -> None:
    payload = json.dumps({"message": f"Blocked by DevForge Docker Socket Proxy: {reason}"}).encode("utf-8")
    resp = (
        f"HTTP/1.1 403 Forbidden\r\n"
        f"Content-Type: application/json\r\n"
        f"Content-Length: {len(payload)}\r\n"
        f"Connection: close\r\n\r\n"
    ).encode("latin1") + payload
    writer.write(resp)
    await writer.drain()


async def pipe_raw(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
    try:
        while True:
            data = await reader.read(16384)
            if not data:
                break
            writer.write(data)
            await writer.drain()
    except Exception:
        pass
    finally:
        try:
            if writer.can_write_eof():
                writer.write_eof()
        except Exception:
            pass


async def handle_client(client_reader: asyncio.StreamReader, client_writer: asyncio.StreamWriter) -> None:
    uds_reader: asyncio.StreamReader | None = None
    uds_writer: asyncio.StreamWriter | None = None
    try:
        uds_reader, uds_writer = await asyncio.open_unix_connection(DOCKER_SOCK)
        pending_client_bytes = b""

        while True:
            try:
                head_bytes = b""
                buf = pending_client_bytes
                while b"\r\n\r\n" not in buf:
                    data = await client_reader.read(8192)
                    if not data:
                        return
                    buf += data
                    if len(buf) > 65536:
                        await send_forbidden(client_writer, "Header too large")
                        return
                idx = buf.find(b"\r\n\r\n")
                head_bytes = buf[:idx]
                remaining = buf[idx + 4 :]
            except Exception:
                return

            req_line, req_headers = parse_headers(head_bytes)
            parts = req_line.split(" ", 2)
            if len(parts) < 2:
                await send_forbidden(client_writer, "Malformed HTTP request line")
                return
            method, target = parts[0], parts[1]

            allowed, norm_path = is_route_allowed(method, target)
            if not allowed:
                print(f"[docker-proxy] DENIED route {method} {target}", file=sys.stderr, flush=True)
                await send_forbidden(client_writer, f"Endpoint not permitted: {method} {norm_path}")
                return

            body_raw = b""
            decoded_body = b""
            pending_client_bytes = remaining
            te = req_headers.get("transfer-encoding", "").lower()
            cl_str = req_headers.get("content-length")

            if "chunked" in te:
                decoded_body, body_raw = await read_chunked_body(client_reader, remaining)
                pending_client_bytes = b""
            elif cl_str is not None:
                cl = int(cl_str)
                if cl > 0:
                    if len(remaining) >= cl:
                        decoded_body = remaining[:cl]
                        pending_client_bytes = remaining[cl:]
                    else:
                        need = cl - len(remaining)
                        extra = await client_reader.readexactly(need)
                        decoded_body = remaining + extra
                        pending_client_bytes = b""
                    body_raw = decoded_body

            if method.upper() == "POST" and norm_path == "/containers/create":
                ok, reason = validate_create_payload(decoded_body)
                if not ok:
                    print(f"[docker-proxy] DENIED container create: {reason}", file=sys.stderr, flush=True)
                    await send_forbidden(client_writer, reason)
                    return

            # Forward request to Docker Unix socket
            uds_writer.write(head_bytes + b"\r\n\r\n" + body_raw)
            await uds_writer.drain()

            # Read response from Docker Unix socket
            rbuf = b""
            while b"\r\n\r\n" not in rbuf:
                data = await uds_reader.read(8192)
                if not data:
                    return
                rbuf += data
            ridx = rbuf.find(b"\r\n\r\n")
            rhead = rbuf[:ridx]
            rrest = rbuf[ridx + 4 :]
            resp_line, resp_headers = parse_headers(rhead)

            client_writer.write(rhead + b"\r\n\r\n")
            if rrest:
                client_writer.write(rrest)
            await client_writer.drain()

            status_parts = resp_line.split(" ", 2)
            status_code = int(status_parts[1]) if len(status_parts) >= 2 and status_parts[1].isdigit() else 200

            if status_code == 101:
                # Hijacked bidirectional stream (e.g. docker attach during docker run)
                if pending_client_bytes:
                    uds_writer.write(pending_client_bytes)
                    await uds_writer.drain()
                await asyncio.gather(
                    pipe_raw(client_reader, uds_writer),
                    pipe_raw(uds_reader, client_writer),
                )
                return

            if method.upper() == "HEAD" or status_code in (204, 304):
                continue

            rte = resp_headers.get("transfer-encoding", "").lower()
            rcl = resp_headers.get("content-length")
            if "chunked" in rte:
                # Stream chunks from uds_reader to client_writer
                cbuf = bytearray(rrest)
                while True:
                    while b"\r\n" not in cbuf:
                        more = await uds_reader.read(8192)
                        if not more:
                            return
                        client_writer.write(more)
                        await client_writer.drain()
                        cbuf.extend(more)
                    nl = cbuf.find(b"\r\n")
                    sz_line = bytes(cbuf[:nl]).split(b";", 1)[0].strip()
                    del cbuf[: nl + 2]
                    csize = int(sz_line, 16)
                    if csize == 0:
                        while len(cbuf) < 2:
                            more = await uds_reader.read(8192)
                            if not more:
                                break
                            client_writer.write(more)
                            await client_writer.drain()
                            cbuf.extend(more)
                        break
                    need = csize + 2
                    while len(cbuf) < need:
                        more = await uds_reader.read(8192)
                        if not more:
                            return
                        client_writer.write(more)
                        await client_writer.drain()
                        cbuf.extend(more)
                    del cbuf[:need]
            elif rcl is not None:
                rem_len = int(rcl) - len(rrest)
                while rem_len > 0:
                    more = await uds_reader.read(min(16384, rem_len))
                    if not more:
                        return
                    client_writer.write(more)
                    await client_writer.drain()
                    rem_len -= len(more)
            else:
                await pipe_raw(uds_reader, client_writer)
                return

            if req_headers.get("connection", "").lower() == "close" or resp_headers.get("connection", "").lower() == "close":
                return
    except Exception as exc:
        print(f"[docker-proxy] connection error: {exc}", file=sys.stderr, flush=True)
    finally:
        if uds_writer:
            uds_writer.close()
        client_writer.close()


async def main() -> None:
    server = await asyncio.start_server(handle_client, LISTEN_HOST, LISTEN_PORT)
    print(
        f"[docker-proxy] Listening on {LISTEN_HOST}:{LISTEN_PORT} -> {DOCKER_SOCK} "
        f"(images={sorted(ALLOWED_IMAGES)}, volumes={sorted(ALLOWED_VOLUMES)})",
        flush=True,
    )
    async with server:
        await server.serve_forever()


if __name__ == "__main__":
    asyncio.run(main())

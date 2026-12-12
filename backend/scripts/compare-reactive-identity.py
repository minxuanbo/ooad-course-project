"""比较同一份虚构数据上的 FullPower MVC 与 WebFlux HTTP 读取。"""

import argparse
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from http.client import HTTPException
from ipaddress import ip_address
import json
import os
from pathlib import Path
from statistics import median
from threading import Event, Thread
from time import perf_counter
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen


def loopback(value):
    """复跑只接受本机隔离服务，避免压到真实流量。"""
    origin = urlsplit(value)
    try:
        valid = ip_address(origin.hostname).is_loopback
    except ValueError:
        valid = origin.hostname == "localhost"
    if (not valid or origin.scheme != "http" or not origin.port or origin.username
            or origin.password or origin.path not in ("", "/") or origin.query or origin.fragment):
        raise argparse.ArgumentTypeError("需要 http://127.0.0.1:<端口> 形式的隔离入口")
    return value.rstrip("/")


def request(origin, path, token=None, body=None):
    """响应只在本机进程内处理，结果文件不含凭据、身份或响应正文。"""
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    data = None if body is None else json.dumps(body).encode("utf-8")
    try:
        response = urlopen(Request(origin + path, data, headers), timeout=12)
    except HTTPError as error:
        response = error
    with response:
        raw = response.read()
        return response.status, json.loads(raw) if raw else None


def tokens(origin):
    """同一测试账号从两个真实会话入口分别取得当前进程的令牌。"""
    password = os.environ["RBAC_COMPARE_PASSWORD"]
    management, admin = request(origin, "/api/auth/login", body={
        "account": os.environ["RBAC_COMPARE_ADMIN_ACCOUNT"], "password": password})
    external, app = request(origin, "/auth/login", body={
        "username": os.environ["RBAC_COMPARE_EXTERNAL_ACCOUNT"], "password": password,
        "systems": [os.environ["RBAC_COMPARE_SYSTEM"]]})
    if management != 200 or external != 200:
        raise RuntimeError(f"虚构账号登录失败：{management}/{external}")
    return admin["data"]["token"], app["accessToken"]


def metric(origin, name, tags=None):
    """读取运行时指标，未装配的连接池指标记为空。"""
    query = urlencode({"tag": tags}) if tags else ""
    status, body = request(origin, "/actuator/metrics/" + name + ("?" + query if query else ""))
    return body["measurements"][0]["value"] if status == 200 else None


def compare_origin(origin, count, workers):
    """以相同并发回放约 3 比 1 的外部与管理读取，附带可控拒绝。"""
    admin, app = tokens(origin)
    paths = [("external", "/auth/me", app, 200)] * 3 + [
        ("management", "/api/me", admin, 200), ("anonymous", "/api/me", None, 401)]
    warm = [request(origin, path, token)[0] for _, path, token, _ in paths]
    if warm != [expected for _, _, _, expected in paths]:
        raise RuntimeError("预热出现意外 HTTP 状态")
    management = request(origin, "/api/me", admin)[1]["data"]
    external = request(origin, "/auth/me", app)[1]
    first_status, first = request(origin, "/auth/departments?page=1&pageSize=1", app)
    end_status, end = request(origin, "/auth/departments?page=2&pageSize=1", app)
    invalid = request(origin, "/auth/departments?page=0&pageSize=0", app)[0]
    if (first_status != 200 or end_status != 200 or invalid != 400
            or len(first["items"]) != 1 or first["total"] != 1 or end["items"]):
        raise RuntimeError(f"目录分页参数边界状态异常：{first_status}/{end_status}/{invalid}")
    directory = (first, end)
    counts_before = route_counts(origin)
    peaks = {"jdbc_active": 0.0, "r2dbc_acquired": 0.0, "r2dbc_pending": 0.0}
    stop = Event()

    def sample():
        """在回放期间持续观察两个池，而不是只读取空闲时的快照。"""
        while not stop.is_set():
            for key, meter, tag in (
                ("jdbc_active", "hikaricp.connections.active", None),
                ("r2dbc_acquired", "rbac.fullpower.reactive.connections", "state:acquired"),
                ("r2dbc_pending", "rbac.fullpower.reactive.connections", "state:pending"),
            ):
                try:
                    value = metric(origin, meter, tag)
                except (URLError, HTTPException, OSError, ValueError):
                    value = None
                if value is not None:
                    peaks[key] = max(peaks[key], value)
            stop.wait(0.03)

    def call(index):
        """HTTP 与传输异常分开记录，只有契约预期状态算成功。"""
        label, path, token, expected = paths[index % len(paths)]
        started = perf_counter()
        try:
            status, _ = request(origin, path, token)
        except (URLError, HTTPException, OSError, ValueError) as failure:
            status = type(failure).__name__
        return label, status, status == expected, (perf_counter() - started) * 1000

    sampler = Thread(target=sample, daemon=True)
    sampler.start()
    started = perf_counter()
    try:
        with ThreadPoolExecutor(max_workers=workers) as executor:
            results = list(executor.map(call, range(count)))
        elapsed = perf_counter() - started
    finally:
        stop.set()
        sampler.join()

    per_route = {}
    for label, *_ in paths:
        selected = [record for record in results if record[0] == label]
        times = sorted(record[3] for record in selected)
        if not times:
            continue
        per_route[label] = {
            "requests": len(times), "errors": sum(not record[2] for record in selected),
            "states": dict(Counter(str(record[1]) for record in selected)),
            "p50_ms": round(median(times), 2),
            "p95_ms": round(times[(len(times) * 95 + 99) // 100 - 1], 2),
        }
    after = route_counts(origin)
    return (management, external, directory), {
        "requests": count, "concurrency": workers, "requests_per_second": round(count / elapsed, 2),
        "unexpected": sum(not row[2] for row in results), "by_route": per_route,
        "peak_sampled_connections": peaks, "directory_statuses": [first_status, end_status, invalid],
        "webflux_counts": {key: after[key] - counts_before[key] for key in after},
    }


def route_counts(origin):
    """用真实 WebFlux 路由计数区分两个运行方式。"""
    return {path: metric(origin, "rbac.fullpower.reactive.requests", "path:" + path) or 0
            for path in ("/api/me", "/auth/me")}


def main():
    """固定运行顺序和请求量，输出可复跑的计时、连接与错误指标。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", type=loopback, required=True)
    parser.add_argument("--reactive", type=loopback, required=True)
    parser.add_argument("--requests", type=int, default=500)
    parser.add_argument("--workers", type=int, default=8)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if not 5 <= args.requests <= 10000 or not 1 <= args.workers <= 32:
        parser.error("请求量须为 5 至 10000，并发数为 1 至 32")
    expected, baseline = compare_origin(args.baseline, args.requests, args.workers)
    actual, reactive = compare_origin(args.reactive, args.requests, args.workers)
    same_contract = expected == actual
    result = {"same_contract": same_contract, "mvc": baseline, "webflux": reactive}
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    if (not same_contract or baseline["unexpected"] or reactive["unexpected"]
            or any(baseline["webflux_counts"].values())
            or not all(reactive["webflux_counts"].values())):
        raise SystemExit("HTTP、数据契约或 WebFlux 选路与预期不符")


if __name__ == "__main__":
    main()

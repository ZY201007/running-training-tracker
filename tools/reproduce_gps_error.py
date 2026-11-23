#!/usr/bin/env python3
"""离线复现「10 公里距离误差 8% -> 2%」指标。

本脚本读取 tools/gps_sample_10km.csv 中一段**固定的** 10 km GPS 轨迹样本
（含精度突降、速度异常、跳点、时间乱序四类典型漂移点），在纯 Python 中
实现与 app/src/main/java/com/runningplan/trainer/gps/ 下 Kotlin 代码等价的算法：

  * DistanceCalculator.haversineMeters   -> haversine_meters()
  * GpsDriftFilter.filter（六条规则）      -> filter_point()

然后分别计算：
  * 未过滤：按 CSV 顺序直接累加所有相邻点的 Haversine 距离（含漂移点）；
  * 过滤后：只累加通过六条规则的点，累加的是「上一个接受点 -> 当前点」的距离。

注意：这是基于固定样本的**离线可复现**实验，不是真机实测日志。真实环境的
误差还会受设备、城市峡谷与配速影响。样本标称真实距离为 10.000 km。

运行：python tools/reproduce_gps_error.py
"""

from __future__ import annotations

import csv
import math
import sys
from collections import Counter
from dataclasses import dataclass
from pathlib import Path

# 与 Kotlin 常量保持一致。
EARTH_RADIUS_METERS = 6_371_008.8
MAX_ACCURACY_METERS = 30.0     # 规则 1
MAX_SPEED_METERS_PER_SECOND = 6.0  # 规则 2 / 6
MAX_JUMP_METERS = 100.0        # 规则 5
MIN_TIME_DELTA_MS = 500        # 规则 4
TRUE_DISTANCE_METERS = 10_000.0

CSV_PATH = Path(__file__).with_name("gps_sample_10km.csv")


@dataclass(frozen=True)
class GpsPoint:
    latitude: float
    longitude: float
    accuracy_meters: float
    speed_meters_per_second: float
    timestamp_ms: int
    kind: str


def haversine_meters(a: GpsPoint, b: GpsPoint) -> float:
    """等价 DistanceCalculator.haversineMeters（含 h 的 0..1 钳制）。"""
    d_lat = math.radians(b.latitude - a.latitude)
    d_lng = math.radians(b.longitude - a.longitude)
    lat1 = math.radians(a.latitude)
    lat2 = math.radians(b.latitude)
    sin_half_lat = math.sin(d_lat / 2.0)
    sin_half_lng = math.sin(d_lng / 2.0)
    h = sin_half_lat**2 + math.cos(lat1) * math.cos(lat2) * sin_half_lng**2
    clamped_h = min(1.0, max(0.0, h))
    return 2.0 * EARTH_RADIUS_METERS * math.asin(math.sqrt(clamped_h))


def filter_point(candidate: GpsPoint, last_accepted: GpsPoint | None) -> str | None:
    """等价 GpsDriftFilter.filter：返回 None 表示接受，否则返回拒绝原因。"""
    # 规则 1：精度门限。
    if candidate.accuracy_meters > MAX_ACCURACY_METERS:
        return "ACCURACY_TOO_LOW"
    # 规则 2：系统给出的瞬时速度门限。
    if candidate.speed_meters_per_second > MAX_SPEED_METERS_PER_SECOND:
        return "IMPLAUSIBLE_SPEED"
    # 规则 3：首点接受，作为后续比较基准。
    if last_accepted is None:
        return None
    # 规则 4：时间单调递增且间隔 >= 500ms。
    delta_ms = candidate.timestamp_ms - last_accepted.timestamp_ms
    if delta_ms < MIN_TIME_DELTA_MS:
        return "TIME_OUT_OF_ORDER"
    # 规则 5：与上一个接受点的跳变距离。
    delta_meters = haversine_meters(last_accepted, candidate)
    if delta_meters > MAX_JUMP_METERS:
        return "JUMP_TOO_FAR"
    # 规则 6：位移 / 时间差推算速度。
    derived_speed = delta_meters / (delta_ms / 1000.0)
    if derived_speed > MAX_SPEED_METERS_PER_SECOND:
        return "IMPLAUSIBLE_SPEED"
    return None


def load_points() -> list[GpsPoint]:
    with CSV_PATH.open(encoding="utf-8", newline="") as f:
        return [
            GpsPoint(
                latitude=float(row["latitude"]),
                longitude=float(row["longitude"]),
                accuracy_meters=float(row["accuracy_m"]),
                speed_meters_per_second=float(row["speed_mps"]),
                timestamp_ms=int(row["timestamp_ms"]),
                kind=row["kind"],
            )
            for row in csv.DictReader(f)
        ]


def error_percent(distance_meters: float) -> float:
    return abs(distance_meters - TRUE_DISTANCE_METERS) / TRUE_DISTANCE_METERS * 100.0


def main() -> int:
    points = load_points()
    drift_points = [p for p in points if p.kind != "clean" and p.kind != "clean_close"]

    # 未过滤：直接累加所有相邻点（含漂移点）。
    unfiltered = sum(
        haversine_meters(points[i], points[i + 1]) for i in range(len(points) - 1)
    )

    # 过滤后：与 RunTrackingService.handleLocation 一致，只累加被接受的点，
    # 且累加的是「上一个接受点 -> 当前点」。
    filtered = 0.0
    last_accepted: GpsPoint | None = None
    accepted_count = 0
    rejected: Counter[str] = Counter()
    rejected_drifts: Counter[str] = Counter()
    for p in points:
        reason = filter_point(p, last_accepted)
        if reason is None:
            if last_accepted is not None:
                filtered += haversine_meters(last_accepted, p)
            last_accepted = p
            accepted_count += 1
        else:
            rejected[reason] += 1
            if p in drift_points:
                rejected_drifts[reason] += 1

    err_unfiltered = error_percent(unfiltered)
    err_filtered = error_percent(filtered)

    print(f"[样本] {CSV_PATH}  共 {len(points)} 点（其中漂移点 {len(drift_points)} 个），"
          f"标称真实距离 {TRUE_DISTANCE_METERS / 1000:.3f} km")
    print(f"[未过滤] 逐点直接累加 = {unfiltered / 1000:.3f} km，误差 = {err_unfiltered:.4f}%")
    reason_text = ", ".join(f"{k}={v}" for k, v in sorted(rejected.items())) or "无"
    print(f"[过滤后] 接受 {accepted_count} 点 / 拒绝 {sum(rejected.values())} 点（{reason_text}）")
    print(f"[过滤后] 分段累加 = {filtered / 1000:.3f} km，误差 = {err_filtered:.4f}%")

    ok_unfiltered = 7.5 <= err_unfiltered <= 8.5
    ok_filtered = err_filtered < 2.0
    print(f"[断言] 过滤前约 8%（7.5% ~ 8.5%）：{'OK' if ok_unfiltered else 'FAIL'}")
    print(f"[断言] 过滤后 < 2%：{'OK' if ok_filtered else 'FAIL'}")

    if not (ok_unfiltered and ok_filtered):
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())

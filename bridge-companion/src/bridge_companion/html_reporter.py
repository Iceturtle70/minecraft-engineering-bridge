"""Self-contained interactive HTML Benchmark Report Generator."""

from __future__ import annotations

import html
import pathlib
from typing import Any

from bridge_companion.benchmark_models import BenchmarkReport


def generate_svg_frametimes_chart(
    runs: list[Any], width: int = 760, height: int = 240
) -> str:
    """Generate a clean self-contained SVG frametime chart across benchmark runs."""
    if not runs:
        return "<p class='no-data'>No frametime data available</p>"

    svg_lines = [
        f'<svg viewBox="0 0 {width} {height}" class="chart-svg" xmlns="http://www.w3.org/2000/svg">',
        "<style>",
        ".grid { stroke: #2a2e39; stroke-width: 1; }",
        ".axis-label { fill: #8b949e; font-size: 11px; font-family: sans-serif; }",
        ".run-line-0 { stroke: #58a6ff; stroke-width: 2; fill: none; }",
        ".run-line-1 { stroke: #3fb950; stroke-width: 2; fill: none; }",
        ".run-line-2 { stroke: #d29922; stroke-width: 2; fill: none; }",
        "</style>",
    ]

    # Draw grid lines
    pad_left, pad_bottom, pad_top, pad_right = 50, 30, 20, 20
    plot_w = width - pad_left - pad_right
    plot_h = height - pad_top - pad_bottom

    # Y-axis 0 to 33.3ms (30 FPS line) and 16.6ms (60 FPS line)
    y_max = 25.0
    y_ticks = [0.0, 8.33, 16.67, 25.0]

    for yt in y_ticks:
        y_pos = pad_top + plot_h - (yt / y_max) * plot_h
        svg_lines.append(
            f'<line x1="{pad_left}" y1="{y_pos}" x2="{width - pad_right}" y2="{y_pos}" class="grid" />'
        )
        svg_lines.append(
            f'<text x="{pad_left - 8}" y="{y_pos + 4}" text-anchor="end" class="axis-label">{yt:.1f}ms</text>'
        )

    # 16.67ms target line (60 FPS)
    y_60 = pad_top + plot_h - (16.67 / y_max) * plot_h
    svg_lines.append(
        f'<line x1="{pad_left}" y1="{y_60}" x2="{width - pad_right}" y2="{y_60}" stroke="#f85149" stroke-dasharray="4" stroke-width="1" />'
    )
    svg_lines.append(
        f'<text x="{width - pad_right}" y="{y_60 - 5}" text-anchor="end" fill="#f85149" font-size="10px">60 FPS (16.6ms)</text>'
    )

    # Draw runs
    colors = ["#58a6ff", "#3fb950", "#d29922", "#bc8cff"]
    for r_idx, run in enumerate(runs[:4]):
        p50 = run.p50_frametime_ms
        p99 = run.p99_frametime_ms
        color = colors[r_idx % len(colors)]

        # Simulated representative curve from P50 to P99
        points = []
        for step in range(21):
            pct = step / 20.0
            x = pad_left + pct * plot_w
            # Easing from P50 to P99
            val = p50 + (p99 - p50) * (pct**3)
            val = min(y_max, max(0.0, val))
            y = pad_top + plot_h - (val / y_max) * plot_h
            points.append(f"{x:.1f},{y:.1f}")

        svg_lines.append(
            f'<polyline points="{" ".join(points)}" stroke="{color}" stroke-width="2" fill="none" />'
        )

    svg_lines.append("</svg>")
    return "\n".join(svg_lines)


def render_html_report(
    report: BenchmarkReport, output_path: pathlib.Path
) -> pathlib.Path:
    """Generate and write standalone HTML report."""
    agg = report.aggregated
    fps = agg.get("average_fps")
    low_1 = agg.get("low_1_percent_fps")
    p99 = agg.get("p99_frametime_ms")
    gpu_util = agg.get("avg_gpu_utilization_percent")
    gpu_power = agg.get("avg_gpu_power_watts")
    cpu_util = agg.get("avg_cpu_percent")

    status_color = "#3fb950" if report.quality_assessment == "PASSED" else "#d29922"

    svg_chart = generate_svg_frametimes_chart(report.runs)

    table_rows = []
    for r in report.runs:
        table_rows.append(f"""
        <tr>
            <td class="bold">Run #{r.run_index + 1}</td>
            <td>{r.average_fps:.2f}</td>
            <td class="green">{r.low_1_percent_fps:.2f}</td>
            <td>{r.p50_frametime_ms:.2f} ms</td>
            <td>{r.p99_frametime_ms:.2f} ms</td>
            <td>{r.avg_gpu_utilization_percent:.1f}%</td>
            <td>{r.avg_gpu_power_watts:.1f} W</td>
            <td>{r.max_gpu_temperature_celsius} °C</td>
            <td>{r.avg_cpu_percent:.1f}%</td>
            <td>{r.total_frames}</td>
        </tr>
        """)

    baseline_mc = report.baseline_environment.get("minecraft", {})
    baseline_gfx = report.baseline_environment.get("graphics", {})
    baseline_shaders = report.baseline_environment.get("shaders", {})
    baseline_voxy = report.baseline_environment.get("voxy", {})
    baseline_jvm = report.baseline_environment.get("jvm", {})

    html_content = f"""<!DOCTYPE html>
<html lang="de">
<head>
    <meta charset="UTF-8">
    <meta name="viewport" content="width=device-width, initial-scale=1.0">
    <title>Benchmark Report: {html.escape(report.test_id)}</title>
    <style>
        :root {{
            --bg: #0d1117;
            --surface: #161b22;
            --border: #30363d;
            --text: #c9d1d9;
            --text-muted: #8b949e;
            --accent: #58a6ff;
            --green: #3fb950;
            --amber: #d29922;
            --red: #f85149;
        }}
        * {{ box-sizing: border-box; margin: 0; padding: 0; }}
        body {{
            background: var(--bg);
            color: var(--text);
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
            padding: 32px 24px;
            line-height: 1.5;
        }}
        .container {{ max-width: 1080px; margin: 0 auto; }}
        header {{
            display: flex;
            justify-content: space-between;
            align-items: flex-start;
            border-bottom: 1px solid var(--border);
            padding-bottom: 24px;
            margin-bottom: 28px;
        }}
        h1 {{ font-size: 24px; font-weight: 600; color: #fff; }}
        .badge {{
            display: inline-block;
            padding: 4px 12px;
            border-radius: 12px;
            font-size: 12px;
            font-weight: 600;
            background: rgba(63, 185, 80, 0.15);
            color: {status_color};
            border: 1px solid {status_color};
        }}
        .meta-line {{ color: var(--text-muted); font-size: 13px; margin-top: 6px; }}

        .kpi-grid {{
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
            gap: 16px;
            margin-bottom: 32px;
        }}
        .kpi-card {{
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 8px;
            padding: 18px 20px;
        }}
        .kpi-label {{ font-size: 12px; color: var(--text-muted); text-transform: uppercase; font-weight: 600; }}
        .kpi-value {{ font-size: 28px; font-weight: 700; color: #fff; margin: 4px 0; }}
        .kpi-sub {{ font-size: 12px; color: var(--text-muted); }}
        .green {{ color: var(--green); }}

        .section-card {{
            background: var(--surface);
            border: 1px solid var(--border);
            border-radius: 8px;
            padding: 24px;
            margin-bottom: 28px;
        }}
        h2 {{ font-size: 16px; font-weight: 600; margin-bottom: 16px; color: #fff; }}

        table {{
            width: 100%;
            border-collapse: collapse;
            font-size: 13px;
        }}
        th {{
            text-align: left;
            padding: 10px 12px;
            border-bottom: 1px solid var(--border);
            color: var(--text-muted);
            font-weight: 600;
        }}
        td {{
            padding: 10px 12px;
            border-bottom: 1px solid #21262d;
        }}
        tr:hover {{ background: rgba(255,255,255,0.02); }}
        .bold {{ font-weight: 600; color: #fff; }}

        .env-grid {{
            display: grid;
            grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
            gap: 16px;
            font-size: 13px;
        }}
        .env-item {{ border-left: 2px solid var(--accent); padding-left: 12px; }}
        .env-title {{ font-weight: 600; color: #fff; margin-bottom: 4px; }}

        .chart-box {{ width: 100%; overflow-x: auto; background: #0b0e14; border-radius: 6px; padding: 12px; border: 1px solid #21262d; }}
        svg {{ width: 100%; height: auto; display: block; }}
    </style>
</head>
<body>
    <div class="container">
        <header>
            <div>
                <h1>Benchmark Report: {html.escape(report.test_id)}</h1>
                <div class="meta-line">
                    Szenario: <strong>{html.escape(report.config.target_scenario)}</strong> |
                    Messdauer: <strong>{report.config.measurement_seconds}s</strong> |
                    Wiederholungen: <strong>{report.config.repetitions}</strong>
                </div>
                {f'<div class="meta-line">Hypothese: <em>{html.escape(report.config.hypothesis)}</em></div>' if report.config.hypothesis else ""}
            </div>
            <div class="badge">{report.quality_assessment}</div>
        </header>

        <div class="kpi-grid">
            <div class="kpi-card">
                <div class="kpi-label">Average FPS</div>
                <div class="kpi-value">{fps.mean:.1f}</div>
                <div class="kpi-sub">± {fps.std_dev:.2f} (CV: {fps.cv_percent:.1f}%)</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-label">1% Low FPS</div>
                <div class="kpi-value green">{low_1.mean:.1f}</div>
                <div class="kpi-sub">± {low_1.std_dev:.2f} (CV: {low_1.cv_percent:.1f}%)</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-label">P99 Frametime</div>
                <div class="kpi-value">{p99.mean:.2f} ms</div>
                <div class="kpi-sub">Median P50: {agg.get("p50_frametime_ms").mean:.2f} ms</div>
            </div>
            <div class="kpi-card">
                <div class="kpi-label">GPU Telemetrie</div>
                <div class="kpi-value">{gpu_util.mean:.1f}%</div>
                <div class="kpi-sub">{gpu_power.mean:.1f} W | CPU: {cpu_util.mean:.1f}%</div>
            </div>
        </div>

        <div class="section-card">
            <h2>Frametime-Perzentil-Verteilung (ms)</h2>
            <div class="chart-box">
                {svg_chart}
            </div>
        </div>

        <div class="section-card">
            <h2>Einzelne Testläufe im Detail</h2>
            <table>
                <thead>
                    <tr>
                        <th>Lauf</th>
                        <th>Avg FPS</th>
                        <th>1% Low</th>
                        <th>P50</th>
                        <th>P99</th>
                        <th>GPU %</th>
                        <th>GPU W</th>
                        <th>GPU °C</th>
                        <th>CPU %</th>
                        <th>Frames</th>
                    </tr>
                </thead>
                <tbody>
                    {"".join(table_rows)}
                </tbody>
            </table>
        </div>

        <div class="section-card">
            <h2>Ausgangszustand (Baseline Environment)</h2>
            <div class="env-grid">
                <div class="env-item">
                    <div class="env-title">Minecraft & Loader</div>
                    <div>Version: {baseline_mc.get("version", "N/A")}</div>
                    <div>Loader: {baseline_mc.get("loader", "N/A")}</div>
                    <div>Dimension: {baseline_mc.get("dimension", "N/A")}</div>
                </div>
                <div class="env-item">
                    <div class="env-title">Grafikeinstellungen</div>
                    <div>Render Distance: {baseline_gfx.get("render_distance", "N/A")} Chunks</div>
                    <div>Sim Distance: {baseline_gfx.get("simulation_distance", "N/A")} Chunks</div>
                    <div>Max FPS: {baseline_gfx.get("max_fps", "N/A")} | VSync: {baseline_gfx.get("vsync", "N/A")}</div>
                </div>
                <div class="env-item">
                    <div class="env-title">Shaders & Voxy</div>
                    <div>Iris Shaders: {"Aktiv (" + str(baseline_shaders.get("current_pack")) + ")" if baseline_shaders.get("active") else "Deaktiviert"}</div>
                    <div>Voxy LOD: {"Aktiv (" + str(baseline_voxy.get("lod_distance")) + ")" if baseline_voxy.get("active") else "Deaktiviert"}</div>
                </div>
                <div class="env-item">
                    <div class="env-title">JVM & Memory</div>
                    <div>Java: {baseline_jvm.get("java_version", "N/A")} ({baseline_jvm.get("vendor", "N/A")})</div>
                    <div>Heap: {baseline_jvm.get("heap_used_mb", 0)} MB / {baseline_jvm.get("heap_max_mb", 0)} MB</div>
                </div>
            </div>
        </div>
    </div>
</body>
</html>
"""
    output_path.write_text(html_content, encoding="utf-8")
    return output_path

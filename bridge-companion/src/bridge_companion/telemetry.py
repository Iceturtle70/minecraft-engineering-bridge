"""Hardware telemetry engines for NVIDIA GPU (NVML) and Windows CPU / System metrics."""

from __future__ import annotations

import ctypes
import logging

import psutil
from pydantic import BaseModel

logger = logging.getLogger("Telemetry")


class GpuTelemetrySample(BaseModel):
    """Snapshot of NVIDIA GPU telemetry."""

    device_name: str
    gpu_utilization_percent: int
    memory_utilization_percent: int
    memory_used_mb: int
    memory_total_mb: int
    core_clock_mhz: int
    memory_clock_mhz: int
    temperature_celsius: int
    power_watts: float
    status: str = "VERIFIED"


class CpuTelemetrySample(BaseModel):
    """Snapshot of Windows CPU and System memory telemetry."""

    total_cpu_percent: float
    per_core_percent: list[float]
    memory_used_mb: int
    memory_total_mb: int
    memory_percent: float
    status: str = "VERIFIED"


class NvmlEngine:
    """NVIDIA Management Library (NVML) direct C-bindings engine."""

    NVML_CLOCK_GRAPHICS = 0
    NVML_CLOCK_MEM = 2
    NVML_TEMPERATURE_GPU = 0

    class _NvmlUtilization(ctypes.Structure):
        _fields_ = [("gpu", ctypes.c_uint), ("memory", ctypes.c_uint)]

    class _NvmlMemory(ctypes.Structure):
        _fields_ = [
            ("total", ctypes.c_ulonglong),
            ("free", ctypes.c_ulonglong),
            ("used", ctypes.c_ulonglong),
        ]

    def __init__(self) -> None:
        self.initialized = False
        self.device = None
        self.device_name = "Unknown NVIDIA GPU"
        self._nvml = None

        try:
            self._nvml = ctypes.CDLL("nvml.dll")
            ret = self._nvml.nvmlInit_v2()
            if ret == 0:
                self.device = ctypes.c_void_p()
                self._nvml.nvmlDeviceGetHandleByIndex_v2(0, ctypes.byref(self.device))
                name_buf = ctypes.create_string_buffer(64)
                self._nvml.nvmlDeviceGetName(self.device, name_buf, 64)
                self.device_name = name_buf.value.decode("utf-8")
                self.initialized = True
                logger.info(f"[NVML] Initialized device: {self.device_name}")
            else:
                logger.warning(f"[NVML] nvmlInit_v2 returned status code: {ret}")
        except (OSError, AttributeError, RuntimeError) as e:
            logger.warning(f"[NVML] Failed to load nvml.dll or query device: {e}")

    def sample(self) -> GpuTelemetrySample | None:
        """Capture one instantaneous telemetry sample from the NVIDIA GPU."""
        if not self.initialized or not self.device or not self._nvml:
            return None

        try:
            # Utilization
            rates = self._NvmlUtilization()
            self._nvml.nvmlDeviceGetUtilizationRates(self.device, ctypes.byref(rates))

            # Memory
            mem = self._NvmlMemory()
            self._nvml.nvmlDeviceGetMemoryInfo(self.device, ctypes.byref(mem))

            # Clocks
            core_clock = ctypes.c_uint()
            self._nvml.nvmlDeviceGetClockInfo(
                self.device, self.NVML_CLOCK_GRAPHICS, ctypes.byref(core_clock)
            )

            mem_clock = ctypes.c_uint()
            self._nvml.nvmlDeviceGetClockInfo(
                self.device, self.NVML_CLOCK_MEM, ctypes.byref(mem_clock)
            )

            # Temperature
            temp = ctypes.c_uint()
            self._nvml.nvmlDeviceGetTemperature(
                self.device, self.NVML_TEMPERATURE_GPU, ctypes.byref(temp)
            )

            # Power
            power_mw = ctypes.c_uint()
            self._nvml.nvmlDeviceGetPowerUsage(self.device, ctypes.byref(power_mw))

            return GpuTelemetrySample(
                device_name=self.device_name,
                gpu_utilization_percent=int(rates.gpu),
                memory_utilization_percent=int(rates.memory),
                memory_used_mb=int(mem.used // (1024 * 1024)),
                memory_total_mb=int(mem.total // (1024 * 1024)),
                core_clock_mhz=int(core_clock.value),
                memory_clock_mhz=int(mem_clock.value),
                temperature_celsius=int(temp.value),
                power_watts=round(power_mw.value / 1000.0, 2),
                status="VERIFIED",
            )
        except (OSError, ValueError, AttributeError) as e:
            logger.error(f"[NVML] Error polling GPU telemetry: {e}")
            return None

    def close(self) -> None:
        """Shutdown NVML context."""
        if self.initialized and self._nvml:
            try:
                self._nvml.nvmlShutdown()
            except (OSError, AttributeError) as e:
                logger.debug(f"[NVML] Shutdown note: {e}")
            self.initialized = False


class SystemEngine:
    """Windows system CPU and memory sampler using psutil."""

    @staticmethod
    def sample() -> CpuTelemetrySample:
        """Capture one instantaneous system CPU/memory telemetry sample."""
        per_core = psutil.cpu_percent(interval=None, percpu=True)
        total_cpu = psutil.cpu_percent(interval=None, percpu=False)
        vm = psutil.virtual_memory()

        return CpuTelemetrySample(
            total_cpu_percent=total_cpu,
            per_core_percent=per_core,
            memory_used_mb=int(vm.used // (1024 * 1024)),
            memory_total_mb=int(vm.total // (1024 * 1024)),
            memory_percent=vm.percent,
            status="VERIFIED",
        )

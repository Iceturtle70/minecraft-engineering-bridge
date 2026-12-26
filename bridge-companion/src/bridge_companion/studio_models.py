"""Pydantic v2 models for Bridge 5.1 Live Creative Studio endpoints."""

from __future__ import annotations

from pydantic import BaseModel, Field


class ShaderErrorDetail(BaseModel):
    file: str = ""
    line: int = 0
    stage: str = "COMPILE"
    message: str = ""


class StudioShaderStatusResponse(BaseModel):
    status: str = "OK"
    adapter_type: str = "UNKNOWN"
    iris_installed: bool = False
    shaders_enabled: bool = False
    current_pack: str | None = None
    pipeline_class: str | None = None
    using_iris_pipeline: bool = False
    incompatible_pack: bool = False
    profile_info: str | None = None
    options: dict[str, str] = Field(default_factory=dict)
    available_packs: list[str] = Field(default_factory=list)
    stored_error: str | None = None
    parsed_errors: list[ShaderErrorDetail] = Field(default_factory=list)


class StudioShaderReloadResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    pack_name: str | None = None
    compile_ms: int = 0
    pipeline_class: str | None = None
    using_iris_pipeline: bool = False
    fallback_to_vanilla: bool = False
    stored_error: str | None = None
    parsed_errors: list[ShaderErrorDetail] = Field(default_factory=list)
    new_log_errors: list[str] = Field(default_factory=list)
    applied_options: dict[str, str] = Field(default_factory=dict)
    error: str | None = None


class StudioImageDiffResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    width: int = 0
    height: int = 0
    mse: float = 0.0
    psnr_db: float = 0.0
    mean_abs_diff: float = 0.0
    changed_pixels_percent: float = 0.0
    before_mean_luma: float = 0.0
    after_mean_luma: float = 0.0
    before_clipped_high_percent: float = 0.0
    after_clipped_high_percent: float = 0.0
    before_clipped_low_percent: float = 0.0
    after_clipped_low_percent: float = 0.0
    diff_image_path: str | None = None
    error: str | None = None


class StudioPackEntry(BaseModel):
    id: str
    display_name: str = ""
    enabled: bool = False
    required: bool = False
    kind: str = "RESOURCE"


class StudioPacksResponse(BaseModel):
    status: str = "OK"
    adapter_type: str = "UNKNOWN"
    resource_packs: list[StudioPackEntry] = Field(default_factory=list)
    data_packs: list[StudioPackEntry] = Field(default_factory=list)
    resource_pack_dir: str | None = None
    data_pack_dir: str | None = None


class StudioPackReloadResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    kind: str = "RESOURCE"
    reload_ms: int = 0
    enabled_packs: list[str] = Field(default_factory=list)
    new_errors: list[str] = Field(default_factory=list)
    missing_textures: list[str] = Field(default_factory=list)
    error: str | None = None

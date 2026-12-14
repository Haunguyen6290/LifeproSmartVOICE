-- ===================================================================
-- Migration 0067: Bảng app_releases — tự cập nhật phiên bản (OTA nội bộ)
-- Chạy trên Supabase SQL Editor SAU migration 0066
-- Mục đích: app hỏi ngầm "có bản mới không", tải APK từ Storage, khách bấm 1 cái để cài
-- ===================================================================

CREATE TABLE IF NOT EXISTS app_releases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    -- App nào: 'lifepro' hoặc 'jido' (dùng chung 1 bảng cho cả 2)
    app_id TEXT NOT NULL CHECK (app_id IN ('lifepro', 'jido')),

    version_code INTEGER NOT NULL,           -- VD: 58 (so với BuildConfig.VERSION_CODE)
    version_name TEXT NOT NULL,              -- VD: "2.6.12"
    apk_path TEXT NOT NULL,                  -- Đường dẫn file trong Storage bucket 'apks', VD: "lifepro/SmartVOICE_v2.6.12_release.apk"

    -- Ghi chú cho khách/kỹ thuật (hiện trong dialog "Có bản mới")
    release_notes TEXT DEFAULT '',

    -- Bắt buộc hay tự chọn: true = ép cài (bản vá lỗi nghiêm trọng)
    force_update BOOLEAN DEFAULT FALSE,

    is_active BOOLEAN DEFAULT TRUE,          -- false = ẩn bản này (rollback)
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    CONSTRAINT unique_app_version UNIQUE (app_id, version_code)
);

CREATE INDEX IF NOT EXISTS idx_releases_app_active ON app_releases(app_id, is_active) WHERE is_active = true;

-- RLS: app đọc bằng service_role key (giống bảng boxes)
ALTER TABLE app_releases ENABLE ROW LEVEL SECURITY;

CREATE POLICY "Allow service role all" ON app_releases
    FOR ALL
    TO service_role
    USING (true)
    WITH CHECK (true);

COMMENT ON TABLE app_releases IS 'Danh sách bản phát hành để app tự kiểm tra cập nhật (OTA nội bộ, không qua CH Play)';

-- ===================================================================
-- Storage bucket 'apks' — tạo bằng tay trên Dashboard (Storage > New bucket > tên 'apks', Private)
-- Sau đó chạy 2 policy này để service_role tải lên + app tải về:
-- ===================================================================
-- INSERT INTO storage.buckets (id, name, public) VALUES ('apks', 'apks', false)
--   ON CONFLICT (id) DO NOTHING;
--
-- CREATE POLICY "Service role full access apks" ON storage.objects
--     FOR ALL TO service_role USING (bucket_id = 'apks') WITH CHECK (bucket_id = 'apks');

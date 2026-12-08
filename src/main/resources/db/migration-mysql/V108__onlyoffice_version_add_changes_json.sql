-- onlyoffice_document_version 新增 changes_json 字段，持久化 DS 回调 history.changes 协同轨迹元数据。
-- 用于历史面板展开「子历史记录」与协作者着色：查询时原样回填 refreshHistory 的 history[].changes。
ALTER TABLE onlyoffice_document_version ADD COLUMN changes_json TEXT NULL AFTER editors_json;

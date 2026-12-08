package im.zhaojun.zfile.module.storage.driver.google;

import java.util.Map;

public record GoogleDriveExportFormat(String mimeType, String extension) {

    private static final Map<String, GoogleDriveExportFormat> FORMATS = Map.of(
            "application/vnd.google-apps.document",
            new GoogleDriveExportFormat("application/vnd.openxmlformats-officedocument.wordprocessingml.document", ".docx"),
            "application/vnd.google-apps.spreadsheet",
            new GoogleDriveExportFormat("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", ".xlsx"),
            "application/vnd.google-apps.presentation",
            new GoogleDriveExportFormat("application/vnd.openxmlformats-officedocument.presentationml.presentation", ".pptx"),
            "application/vnd.google-apps.drawing",
            new GoogleDriveExportFormat("application/pdf", ".pdf"),
            "application/vnd.google-apps.script",
            new GoogleDriveExportFormat("application/vnd.google-apps.script+json", ".json"),
            "application/vnd.google-apps.vid",
            new GoogleDriveExportFormat("video/mp4", ".mp4")
    );

    public static GoogleDriveExportFormat forMimeType(String mimeType) {
        return mimeType == null ? null : FORMATS.get(mimeType);
    }

    public String filename(String name) {
        int start = name.length() - extension.length();
        return start >= 0 && name.regionMatches(true, start, extension, 0, extension.length())
                ? name : name + extension;
    }

}
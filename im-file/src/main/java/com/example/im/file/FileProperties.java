package com.example.im.file;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 上传安全策略：大小、扩展名与 MIME 前缀白名单。
 */
@Component
@ConfigurationProperties(prefix = "im.file")
public class FileProperties {

    private long maxSize = 20L * 1024 * 1024;
    private List<String> allowedExtensions = List.of(
            ".png", ".jpg", ".jpeg", ".gif", ".webp", ".mp3", ".wav", ".ogg", ".pdf",
            ".txt", ".doc", ".docx", ".xls", ".xlsx", ".zip");
    private List<String> allowedMimePrefixes = List.of(
            "image/", "audio/", "video/", "text/", "application/pdf",
            "application/msword", "application/vnd.openxmlformats-officedocument",
            "application/vnd.ms-excel", "application/zip", "application/octet-stream");

    public long getMaxSize() {
        return maxSize;
    }

    public void setMaxSize(long maxSize) {
        this.maxSize = maxSize;
    }

    public List<String> getAllowedExtensions() {
        return allowedExtensions;
    }

    public void setAllowedExtensions(List<String> allowedExtensions) {
        this.allowedExtensions = allowedExtensions;
    }

    public List<String> getAllowedMimePrefixes() {
        return allowedMimePrefixes;
    }

    public void setAllowedMimePrefixes(List<String> allowedMimePrefixes) {
        this.allowedMimePrefixes = allowedMimePrefixes;
    }
}

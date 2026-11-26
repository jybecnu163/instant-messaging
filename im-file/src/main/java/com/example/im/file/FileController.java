package com.example.im.file;

import com.example.im.common.ApiResult;
import com.example.im.infra.storage.StoredObject;
import com.example.im.infra.storage.StorageService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final StorageService storageService;

    public FileController(StorageService storageService) {
        this.storageService = storageService;
    }

    @PostMapping("/upload")
    public ApiResult<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                  @RequestParam(value = "duration", required = false, defaultValue = "0") int duration,
                                                  @RequestParam(value = "width", required = false, defaultValue = "0") int width,
                                                  @RequestParam(value = "height", required = false, defaultValue = "0") int height) throws Exception {
        StoredObject stored = storageService.save(
                file.getOriginalFilename(), file.getContentType(), file.getBytes());
        String contentType = file.getContentType() == null ? "" : file.getContentType();
        String msgType = contentType.startsWith("image/") ? "IMAGE"
                : contentType.startsWith("audio/") ? "VOICE" : "FILE";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("msgType", msgType);
        data.put("url", stored.getUrl());
        data.put("fileName", file.getOriginalFilename());
        data.put("size", stored.getSize());
        data.put("mimeType", contentType);
        data.put("duration", duration);
        data.put("width", width);
        data.put("height", height);
        data.put("checksum", "");
        return ApiResult.ok(data);
    }
}

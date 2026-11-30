package com.example.im.file;

import com.example.im.common.ApiResult;
import com.example.im.common.BizException;
import com.example.im.common.ErrorCode;
import com.example.im.infra.storage.StoredObject;
import com.example.im.infra.storage.StorageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
public class FileController {

    private static final Pattern OBJECT_KEY = Pattern.compile("^[a-f0-9]{32}(\\.[a-zA-Z0-9]{1,8})?$");

    private final StorageService storageService;
    private final FileProperties properties;

    @Value("${im.file.base-dir:./data/files}")
    private String baseDir;

    public FileController(StorageService storageService, FileProperties properties) {
        this.storageService = storageService;
        this.properties = properties;
    }

    @PostMapping("/api/files/upload")
    public ApiResult<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                                 @RequestParam(value = "duration", required = false, defaultValue = "0") int duration,
                                                 @RequestParam(value = "width", required = false, defaultValue = "0") int width,
                                                 @RequestParam(value = "height", required = false, defaultValue = "0") int height) throws Exception {
        if (file.isEmpty() || file.getSize() > properties.getMaxSize()) {
            throw new BizException(ErrorCode.PARAM_ERROR, "文件为空或超过大小限制");
        }
        String originalName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String extension = extensionOf(originalName).toLowerCase(Locale.ROOT);
        if (!extension.isEmpty() && !properties.getAllowedExtensions().contains(extension)) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不支持的文件类型");
        }
        String contentType = file.getContentType() == null ? "" : file.getContentType();
        boolean mimeAllowed = properties.getAllowedMimePrefixes().stream()
                .anyMatch(prefix -> contentType.toLowerCase(Locale.ROOT).startsWith(prefix));
        if (!contentType.isEmpty() && !mimeAllowed) {
            throw new BizException(ErrorCode.PARAM_ERROR, "不支持的 MIME 类型");
        }
        byte[] bytes = file.getBytes();
        String checksum = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(bytes));
        StoredObject stored = storageService.save(originalName, contentType, bytes);
        String msgType = contentType.startsWith("image/") ? "IMAGE"
                : contentType.startsWith("audio/") ? "VOICE" : "FILE";
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("msgType", msgType);
        data.put("url", stored.getUrl());
        data.put("fileName", originalName);
        data.put("size", stored.getSize());
        data.put("mimeType", contentType);
        data.put("duration", duration);
        data.put("width", width);
        data.put("height", height);
        data.put("checksum", checksum);
        data.put("objectKey", stored.getObjectKey());
        return ApiResult.ok(data);
    }

    /**
     * 受控文件访问：鉴权过滤器要求 token（支持 ?token= 供 img/audio 标签使用），并校验 objectKey 格式。
     */
    @GetMapping("/files/{objectKey}")
    public ResponseEntity<Resource> download(@PathVariable("objectKey") String objectKey) throws Exception {
        if (!OBJECT_KEY.matcher(objectKey).matches()) {
            return ResponseEntity.badRequest().build();
        }
        Path base = Paths.get(baseDir).toAbsolutePath().normalize();
        Path target = base.resolve(objectKey).normalize();
        if (!target.startsWith(base)) {
            return ResponseEntity.badRequest().build();
        }
        if (!Files.exists(target)) {
            return ResponseEntity.notFound().build();
        }
        String contentType = Files.probeContentType(target);
        MediaType mediaType = contentType == null ? MediaType.APPLICATION_OCTET_STREAM : MediaType.parseMediaType(contentType);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + objectKey + "\"")
                .contentType(mediaType)
                .body(new FileSystemResource(target));
    }

    private String extensionOf(String fileName) {
        int index = fileName.lastIndexOf('.');
        return index > 0 ? fileName.substring(index) : "";
    }
}

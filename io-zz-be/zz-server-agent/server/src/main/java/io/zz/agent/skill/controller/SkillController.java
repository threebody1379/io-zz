package io.zz.agent.skill.controller;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.google.common.base.Strings;
import io.zz.agent.config.AgentProperties;
import io.zz.agent.skill.entity.Skill;
import io.zz.agent.skill.entity.SkillTool;
import io.zz.agent.skill.service.SkillService;
import io.zz.agent.skill.service.SkillUploadService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.WebOption;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.io.File;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 用户技能（保存用户上传的 skill）。
 */
@RestController
@RequestMapping("/skill")
@RequiredArgsConstructor
public class SkillController {
    private final SkillService skillService;
    private final SkillUploadService skillUploadService;
    private final AgentProperties agentProperties;

    @PostMapping("/web-options")
    public Map<String, List<WebOption>> webOptions() {
        return Map.of("statuses", Arrays.stream(EnableEnum.values())
                .map(e -> WebOption.builder().code(e.name()).name(e.getDesc()).build())
                .collect(Collectors.toList()));
    }

    @PostMapping("/page")
    public IPage<SkillService.SkillDTO> page(@RequestBody SkillService.PageReq req) {
        return skillService.page(req);
    }

    @PostMapping("/list")
    public List<SkillService.SkillDTO> list(@RequestBody SkillService.ListReq req) {
        return skillService.list(req);
    }

    @PostMapping("/detail")
    public SkillService.SkillDTO detail(@RequestBody SkillService.ListReq req) {
        Zssert.checkNonNull(req.getId(), "ID不能为空");
        req.setNeedTools(true);
        return skillService.list(req).stream().findFirst()
                .orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);
    }

    @PostMapping("/upsert")
    public SkillService.UpsertDTO upsert(@RequestBody @Validated UpsertReq req, WebOperator operator) {
        return skillService.upsert(req.toReq(operator));
    }

    /**
     * 上传压缩包（zip / tar / tar.gz / tgz 等）创建/更新技能：
     * 解压、校验、落地目录由 {@link SkillUploadService} 处理，这里只负责组装并落库。
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public SkillService.UpsertDTO upload(@RequestPart("file") MultipartFile file,
                                         @ModelAttribute UploadReq req,
                                         WebOperator operator) {
        Zssert.checkStringNotEmpty(req.getName(), ResultCode.INVALID_PARAMS, "技能名称不能为空");

        String uri = skillUploadService.upload(file, operator.getTenantId());
        String filename = Optional.ofNullable(file.getOriginalFilename()).orElse(StringUtils.EMPTY)
                .replace(".*[/\\\\]", "");

        return skillService.upsert(SkillService.UpsertReq.builder()
                .skill(Skill.builder()
                        .id(req.getId())
                        .code(req.getCode())
                        .name(req.getName())
                        .description(req.getDescription())
                        .uri(uri)
                        .filename(filename)
                        .status(req.getStatus())
                        .build())
                .scene(req.getId() == null ? "上传新增技能" : "上传更新技能")
                .operator(operator)
                .build());
    }

    /**
     * 下载技能：按 id 取 skill，校验租户与资源路径后将落地目录实时压缩为 zip 流式返回。
     */
    @GetMapping("/download")
    public ResponseEntity<StreamingResponseBody> download(@RequestParam("id") Long id, WebOperator operator) {
        Zssert.checkNonNull(id, "ID不能为空");
        SkillService.SkillDTO skill = skillService.list(SkillService.ListReq.builder().id(id).build())
                .stream().findFirst().orElseThrow(ResultCode.ENTITY_NOT_FOUND::toException);

        Path root = Paths.get(agentProperties.getSkill().getUploadDir()).toAbsolutePath().normalize();
        Path dir = root.resolve(skill.getUri()).normalize();
        // 防目录穿越：解析后的真实路径必须仍在 upload-dir 内
        Zssert.check(dir.startsWith(root), ResultCode.INVALID_PARAMS, "非法的资源路径");
        Zssert.check(Files.exists(dir) && Files.isDirectory(dir), ResultCode.ENTITY_NOT_FOUND, "技能资源不存在");

        String filename = Optional.ofNullable(Strings.emptyToNull(skill.getFilename())).orElse("skill.zip");
        String encodedName = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
        StreamingResponseBody body = out -> {
            try (ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out)) {
                zipDir(dir, dir, zos);
            }
        };
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + encodedName + "\"; filename*=UTF-8''" + encodedName)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(body);
    }

    private void zipDir(Path rootDir, Path current, ZipArchiveOutputStream zos) throws java.io.IOException {
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(current)) {
            for (Path child : ds) {
                if (Files.isDirectory(child)) {
                    zipDir(rootDir, child, zos);
                } else {
                    String entryName = rootDir.relativize(child).toString().replace(File.separatorChar, '/');
                    ZipArchiveEntry entry = new ZipArchiveEntry(entryName);
                    zos.putArchiveEntry(entry);
                    Files.copy(child, zos);
                    zos.closeArchiveEntry();
                }
            }
        }
    }

    /**
     * HTTP 层请求体：字段命名对前端友好，toReq() 转成 Service 领域模型。
     */
    @Data
    static class UpsertReq {
        Long id;
        String code;
        String name;
        String description;
        String uri;
        EnableEnum status;
        List<Skill.Context> context;
        /**
         * 工具项：无 id 新增、有 id 更新；更新项不允许携带 skillId
         */
        List<SkillTool> tools;
        /**
         * 待解除的工具关联 id（skill_tool.id），传入即删除对应子表记录
         */
        Set<Long> disableTools;

        public SkillService.UpsertReq toReq(WebOperator operator) {
            return SkillService.UpsertReq.builder()
                    .skill(Skill.builder()
                            .id(id)
                            .code(code)
                            .name(name)
                            .description(description)
                            .uri(uri)
                            .status(status)
                            .context(context)
                            .build())
                    .tools(tools)
                    .disableTools(disableTools)
                    .scene(id == null ? "新增技能" : "更新技能")
                    .operator(operator)
                    .build();
        }
    }

    /**
     * 上传请求：文件走 @RequestPart，其余元数据为表单字段（@ModelAttribute 绑定）。
     */
    @Data
    static class UploadReq {
        Long id;
        String code;
        String name;
        String description;
        EnableEnum status;
    }
}

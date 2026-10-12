package io.zz.agent.skill.service.impl;

import io.zz.agent.config.AgentProperties;
import io.zz.agent.skill.service.SkillUploadService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.compress.archivers.ArchiveEntry;
import org.apache.commons.compress.archivers.ArchiveException;
import org.apache.commons.compress.archivers.ArchiveStreamFactory;
import org.apache.commons.compress.compressors.CompressorException;
import org.apache.commons.compress.compressors.CompressorStreamFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 技能压缩包上传实现：解压到 {@code io.zz.agent.skill.upload-dir/{tenantId}/{uuid}}，校验合法性，
 * 返回相对 upload-dir 的路径（uri）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SkillUploadServiceImpl implements SkillUploadService {

    private final AgentProperties agentProperties;

    @Override
    public String upload(MultipartFile file, Long tenantId) {
        Zssert.checkNonNull(file, "文件不能为空");
        Zssert.check(!file.isEmpty(), ResultCode.INVALID_PARAMS, "上传文件不能为空");

        Path root = Paths.get(agentProperties.getSkill().getUploadDir()).toAbsolutePath().normalize();
        String tenantDir = String.valueOf(tenantId == null ? 0L : tenantId);
        Path targetDir = root.resolve(tenantDir).resolve(UUIDBuilder.generateLongUuid());

        try {
            Files.createDirectories(root);
            // 重新上传同名技能时清空旧目录，保证幂等
            if (Files.exists(targetDir)) {
                deleteRecursively(targetDir);
            }
            Files.createDirectories(targetDir);
            try (InputStream in = new BufferedInputStream(file.getInputStream())) {
                extract(in, targetDir);
            }
            validateSkillPackage(targetDir);
        } catch (Exception e) {
            // 解压或校验失败：清理已落盘内容，避免孤儿目录
            deleteQuietly(targetDir);
            if (e instanceof RuntimeException re) {
                throw re;
            }
            throw ResultCode.RUNTIME_EXCEPTION.toException("解压技能文件失败：{}", e.getMessage());
        }

        // uri 存相对 upload-dir 的路径，便于跨环境/静态资源访问
        return root.relativize(targetDir).toString().replace(java.io.File.separatorChar, '/');
    }

    /**
     * 自动识别并解压：先尝试 gzip/bzip2 等压缩流解一层（zip 不受影响），
     * 再按归档格式（zip/tar/...）解包；全程做 Zip Slip 防护。
     */
    private void extract(InputStream in, Path targetDir) throws IOException {
        Path targetDirNorm = targetDir.toAbsolutePath().normalize();
        BufferedInputStream buffered = new BufferedInputStream(in);
        InputStream decompressed = decompressIfNeeded(buffered);
        try (var ais = new ArchiveStreamFactory().createArchiveInputStream(decompressed)) {
            ArchiveEntry entry;
            while ((entry = ais.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                Path resolved = targetDirNorm.resolve(entry.getName()).normalize();
                if (!resolved.startsWith(targetDirNorm)) {
                    throw new IOException("非法的压缩包条目：" + entry.getName());
                }
                Path parent = resolved.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Files.copy(ais, resolved, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (ArchiveException e) {
            throw new IOException("不支持的压缩包格式：" + e.getMessage(), e);
        }
    }

    private InputStream decompressIfNeeded(BufferedInputStream in) throws IOException {
        in.mark(2048);
        try {
            return new CompressorStreamFactory().createCompressorInputStream(in);
        } catch (CompressorException e) {
            try {
                in.reset();
            } catch (IOException ignore) {
                // 不支持的压缩流：回退为原始归档流
            }
            return in;
        }
    }

    /**
     * 校验解压后的技能包合法性：
     * - 配置了 requiredEntryFile：包内（任意层级）必须存在该文件；
     * - 未配置：至少包含一个文件（非空）。
     */
    private void validateSkillPackage(Path dir) throws IOException {
        String required = agentProperties.getSkill().getRequiredEntryFile();
        if (required != null && !required.isBlank()) {
            boolean found = Files.walk(dir)
                    .anyMatch(p -> Files.isRegularFile(p) && p.getFileName().toString().equals(required.trim()));
            Zssert.check(found, ResultCode.INVALID_PARAMS, "技能包缺少必需文件：{}", required.trim());
        } else {
            boolean nonEmpty = Files.walk(dir).anyMatch(Files::isRegularFile);
            Zssert.check(nonEmpty, ResultCode.INVALID_PARAMS, "技能包为空，未包含任何文件");
        }
    }

    private void deleteRecursively(Path path) throws IOException {
        if (Files.isDirectory(path)) {
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(path)) {
                for (Path child : ds) {
                    deleteRecursively(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }

    private void deleteQuietly(Path path) {
        try {
            deleteRecursively(path);
        } catch (IOException ignore) {
            // 清理失败不阻断主流程
        }
    }
}

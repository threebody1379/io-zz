package io.zz.agent.skill.service;

import org.springframework.web.multipart.MultipartFile;

/**
 * 技能压缩包上传：解压到配置目录、合法性校验，返回相对 upload-dir 的 uri。
 */
public interface SkillUploadService {

    /**
     * @param file     上传的压缩包（zip / tar / tar.gz / tgz 等）
     * @param tenantId 租户ID，用作落地子目录，实现租户隔离
     * @return 相对 upload-dir 的 uri（正斜杠分隔，形如 {tenantId}/{uuid}）
     */
    String upload(MultipartFile file, Long tenantId);
}

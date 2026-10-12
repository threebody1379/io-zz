package io.zz.infra.oss.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.google.common.io.Files;
import io.zz.infra.oss.api.OssApi;
import io.zz.infra.oss.dao.OssFileMapper;
import io.zz.infra.oss.entity.OssFile;
import io.zz.infra.oss.provider.StorageProvider;
import io.zz.infra.oss.service.OssFileService;
import io.zz.infra.oss.service.OssProviderService;
import io.zz.infra.oss.service.OssService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;

import java.io.ByteArrayInputStream;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 对象存储上传与地址生成：
 * <ol>
 *     <li>通过 {@link OssProviderService#getSuitableProvider} 按 桶别名/类型/默认 选桶；</li>
 *     <li>校验桶规则（禁止/允许后缀、大小上限，空规则不限制）；</li>
 *     <li>委托 {@link StorageProvider#putObject} 上传；</li>
 *     <li>落库 {@code oss_file}（复用 {@link OssFileService#upsert}，保证事件发出）；</li>
 *     <li>{@link #getObjectUrls} 按 oss_file.url 反查记录，路由到所属服务商批量生成可访问地址。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OssServiceImpl implements OssService {

    private final OssProviderService ossProviderService;
    private final OssFileService ossFileService;
    private final OssFileMapper ossFileMapper;

    @Override
    public OssApi.UploadResp putStreamObject(OssApi.UploadByteReq req, WebOperator operator) {
        Zssert.checkNonNull(req, "上传请求不能为空");
        String fileName = StringUtils.trimToNull(req.getFileName());
        Zssert.checkStringNotEmpty(fileName, "文件名不能为空");
        Zssert.checkNonNull(req.getBytes(), "上传内容不能为空");

        OssProviderService.OssProviderVO vo = ossProviderService.getSuitableProvider(req.getBucketAlias(), req.getProviderType());
        Zssert.checkNonNull(vo.getProvider(), "未找到合适的存储服务商");
        checkBucketRule(vo, fileName, Long.valueOf(req.getBytes().length));

        // 对象 key：业务类型/时间戳_文件名.后缀（同文件按时间戳区分）
        String fileKey = Optional.ofNullable(StringUtils.trimToNull(req.getBizType()))
                .map(e -> Strings.CS.appendIfMissing(e, "/"))
                .orElse(StringUtils.EMPTY)
                + System.currentTimeMillis() + "_" + fileName;

        StorageProvider.ObjectMetaResp meta = vo.getProvider().putObject(StorageProvider.PutObjectReq.builder()
                .bucketName(vo.getBucketName())
                .objectName(fileKey)
                .stream(new ByteArrayInputStream(req.getBytes()))
                .build());

        String suffix = Files.getFileExtension(fileName);
        // url = 访问基址（endpoint/bucketName）+ 对象 key；可访问/预览地址统一走 provider 接口生成
        String url = vo.getUrl() + fileKey;
        OssFile file = OssFile.builder()
                .fileKey(fileKey)
                .providerId(vo.getProviderId())
                .bucketId(vo.getBucketId())
                .name(fileName)
                .suffix(suffix)
                .fileType(OssFile.FileType.of(suffix))
                .mime(Optional.ofNullable(StringUtils.trimToNull(req.getContentType())).orElse(meta.getContentType()))
                .size(Optional.ofNullable(req.getFileSize()).orElse(meta.getFileSize()))
                .url(url)
                .bizType(StringUtils.trimToNull(req.getBizType()))
                .bizNo(StringUtils.trimToNull(req.getBizNo()))
                .uploadTime(LocalDateTime.now())
                .build();
        OssFileService.UpsertDTO upserted = ossFileService.upsert(OssFileService.UpsertReq.builder()
                .file(file)
                .scene("对象存储上传")
                .operator(operator)
                .build());

        String fileUrl = upserted.getFile().getUrl();
        return OssApi.UploadResp.builder()
                .bucketAlias(vo.getBucketAlias())
                .fileKey(upserted.getFile().getFileKey())
                .url(fileUrl)
                .previewUrl(BooleanUtils.isTrue(req.getNeedPreviewUrl())
                        ? getObjectUrls(Set.of(fileUrl)).get(fileUrl)
                        : null)
                .md5(meta.getETag())
                .build();
    }

    @Override
    public Map<String, String> getObjectUrls(Set<String> urls) {
        if (CollectionUtils.isEmpty(urls)) {
            return Map.of();
        }
        List<OssFile> files = ossFileMapper.selectList(Wrappers.<OssFile>lambdaQuery()
                .in(OssFile::getUrl, urls)
                .last("limit 10000"));
        if (files.isEmpty()) {
            return Map.of();
        }
        // 按桶分组，经各自 provider 批量生成可访问地址
        Map<Long, Set<String>> groupByBucket = files.stream()
                .collect(Collectors.groupingBy(OssFile::getBucketId,
                        Collectors.mapping(OssFile::getUrl, Collectors.toSet())));
        Map<Long, OssProviderService.OssProviderVO> providerByBucket =
                ossProviderService.getByBucketIds(groupByBucket.keySet());

        Map<String, String> result = new LinkedHashMap<>();
        groupByBucket.forEach((bucketId, urlsOfBucket) -> {
            OssProviderService.OssProviderVO vo = providerByBucket.get(bucketId);
            if (vo == null || vo.getProvider() == null) {
                return;
            }
            result.putAll(vo.getProvider().getObjectUrls(urlsOfBucket));
        });
        return result;
    }

    /**
     * 桶规则校验：空规则不限制；forbiddenSuffix 优先于 allowSuffix；无扩展名时跳过后缀规则。
     */
    private void checkBucketRule(OssProviderService.OssProviderVO vo, String fileName, Long size) {
        String suffix = Files.getFileExtension(fileName);
        if (!suffix.isEmpty()) {
            String ext = suffix.toLowerCase(Locale.ROOT);
            if (!CollectionUtils.isEmpty(vo.getForbiddenSuffix()) && vo.getForbiddenSuffix().contains(ext)) {
                throw ResultCode.INVALID_PARAMS.toException("禁止上传 ." + ext + " 文件");
            }
            if (!CollectionUtils.isEmpty(vo.getAllowSuffix()) && !vo.getAllowSuffix().contains(ext)) {
                throw ResultCode.INVALID_PARAMS.toException("仅允许上传 " + vo.getAllowSuffix() + " 文件");
            }
        }
        if (size != null && vo.getLimitFileSize() != null && vo.getLimitFileSize() > 0
                && size > vo.getLimitFileSize()) {
            throw ResultCode.INVALID_PARAMS.toException("文件大小超过限制（" + vo.getLimitFileSize() + " 字节）");
        }
    }
}

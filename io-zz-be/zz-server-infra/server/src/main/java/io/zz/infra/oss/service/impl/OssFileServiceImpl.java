package io.zz.infra.oss.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.infra.oss.dao.OssFileMapper;
import io.zz.infra.oss.entity.OssFile;
import io.zz.infra.oss.event.inner.OssEventCode;
import io.zz.infra.oss.event.inner.payload.OssFileUpsertedPayload;
import io.zz.infra.oss.service.OssBeanConverter;
import io.zz.infra.oss.service.OssFileService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.utils.UUIDBuilder;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.event.producer.EventProducer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OssFileServiceImpl extends ServiceImpl<OssFileMapper, OssFile> implements OssFileService {

    private final EventProducer eventProducer;
    private final OssBeanConverter ossBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        OssFile file = req.getFile();
        Zssert.checkNonNull(file, "文件记录不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue
        OssFileDTO exist = Optional.ofNullable(file.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);

        boolean isChanged;
        if (file.getId() == null) {
            Zssert.checkStringNotEmpty(file.getFileKey(), "文件 key 不能为空");
            Zssert.checkNonNull(file.getProviderId(), "所属服务商不能为空");
            file.setCreator(req.getOperator().getOperatorName());
            file.setCreatorId(req.getOperator().getOperatorId());
            file.setModifier(req.getOperator().getOperatorName());
            file.setModifierId(req.getOperator().getOperatorId());
            if (file.getUploadTime() == null) {
                file.setUploadTime(LocalDateTime.now());
            }

            // 登记场景未提供 fileKey 时自动生成；上传流程已生成 fileKey 时保留
            if (StringUtils.isBlank(file.getFileKey())) {
                file.setFileKey(UUIDBuilder.generateLongUuid());
            }

            isChanged = true;
            save(file);
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(file, "id");
            file.setModifier(req.getOperator().getOperatorName());
            file.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(file);
        }

        OssFileDTO upserted = list(ListReq.builder().id(file.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(OssEventCode.OSS_FILE_UPSERTED,
                    OssFileUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .file(upserted)
                .build();
    }

    @Override
    public IPage<OssFileDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<OssFile> wrapper = req.toQueryWrapper();
        IPage<OssFile> page = page(PageConverter.toMybatis(req, OssFile.class), wrapper);

        return page.convert(ossBeanConverter::fromOssFile);
    }

    @Override
    public List<OssFileDTO> list(ListReq req) {
        QueryWrapper<OssFile> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(ossBeanConverter::fromOssFile)
                .collect(Collectors.toList());
    }
}

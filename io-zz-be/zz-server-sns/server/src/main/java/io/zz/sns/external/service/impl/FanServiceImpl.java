package io.zz.sns.external.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.sns.external.dao.FanMapper;
import io.zz.sns.external.entity.Fan;
import io.zz.sns.external.service.BeanConverter;
import io.zz.sns.external.service.FanService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class FanServiceImpl extends ServiceImpl<FanMapper, Fan> implements FanService {

    /** 建表时仅 follow_time / ext 可空，其余列即使清空也要写空串 */
    private static final Set<String> NULLABLE_FIELDS = Set.of("followTime", "ext");

    private final BeanConverter beanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Fan fan = req.getFan();
        Zssert.checkNonNull(fan, "粉丝信息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：身份字段不可变校验 + 事件 oldValue
        FanDTO exist = Optional.ofNullable(fan.getId())
                .map(id -> list(ListReq.builder().id(id).build()).stream().findFirst().orElse(null))
                .orElse(null);
        Zssert.check(fan.getId() == null || exist != null, ResultCode.ENTITY_NOT_FOUND, "粉丝不存在");

        if (exist == null) {
            Zssert.checkNonNull(fan.getPlatform(), ResultCode.INVALID_PARAMS, "平台不能为空");
            Zssert.checkNonNull(fan.getAccountId(), ResultCode.INVALID_PARAMS, "账号ID不能为空");
            Zssert.checkStringNotEmpty(fan.getPlatformFanId(), ResultCode.INVALID_PARAMS, "平台粉丝ID不能为空");
            if (fan.getStatus() == null) {
                fan.setStatus(Fan.FollowStatus.FOLLOWED);
            }
        } else {
            // 身份字段创建后不可改，否则与账号 / 平台粉丝 ID 脱节
            Zssert.check(fan.getPlatform() == null || fan.getPlatform() == exist.getPlatform(),
                    ResultCode.INVALID_PARAMS, "平台不能修改");
            Zssert.check(fan.getAccountId() == null || fan.getAccountId().equals(exist.getAccountId()),
                    ResultCode.INVALID_PARAMS, "账号不能修改");
            Zssert.check(fan.getPlatformFanId() == null
                            || fan.getPlatformFanId().equals(exist.getPlatformFanId()),
                    ResultCode.INVALID_PARAMS, "平台粉丝ID不能修改");
        }

        List<String> nullFields = req.getUpdateNullFields() == null
                ? new ArrayList<>() : new ArrayList<>(req.getUpdateNullFields());
        req.setUpdateNullFields(nullFields);

        if (exist == null) {
            fan.setCreator(req.getOperator().getOperatorName());
            fan.setCreatorId(req.getOperator().getOperatorId());
            fan.setModifier(req.getOperator().getOperatorName());
            fan.setModifierId(req.getOperator().getOperatorId());
            try {
                save(fan);
            } catch (DuplicateKeyException e) {
                // 并发下「先查后插」拦不住重码，唯一键异常统一翻译成参数错误
                throw ResultCode.INVALID_PARAMS.toException("该粉丝已存在");
            }
        } else {
            fan.setModifier(req.getOperator().getOperatorName());
            fan.setModifierId(req.getOperator().getOperatorId());
            if (MybatisPlusHelper.nonNullContent(fan, "id")) {
                updateById(fan);
            }
            if (!nullFields.isEmpty()) {
                UpdateWrapper<Fan> nullUpdater = Wrappers.<Fan>update().eq("id", fan.getId())
                        .set("modifier", req.getOperator().getOperatorName())
                        .set("modifier_id", req.getOperator().getOperatorId());
                nullFields.forEach(field -> {
                    Zssert.check(NULLABLE_FIELDS.contains(field), ResultCode.INVALID_PARAMS,
                            "字段[{}]不允许置空", field);
                    nullUpdater.set(EntityColumnUtils.columnOf(Fan.class, field), null);
                });
                update(nullUpdater);
            }
        }

        return list(ListReq.builder().id(fan.getId()).build()).stream()
                .findFirst().map(upserted -> UpsertDTO.builder().fan(upserted).build())
                .orElseThrow(ResultCode.INVALID_PARAMS::toException);
    }

    @Override
    public BatchUpsertDTO upsertBatch(BatchUpsertReq req) {
        Zssert.checkNonNull(req, "批量 upsert 请求不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        List<Fan> fans = req.getFans();
        if (CollectionUtils.isEmpty(fans)) {
            return BatchUpsertDTO.builder().inserted(0).updated(0).build();
        }

        // insert / update 分两批提交：id 为空是新增，否则是更新
        List<Fan> inserts = fans.stream().filter(f -> f.getId() == null).toList();
        List<Fan> updates = fans.stream().filter(f -> f.getId() != null).toList();
        inserts.forEach(f -> {
            f.setCreator(req.getOperator().getOperatorName());
            f.setCreatorId(req.getOperator().getOperatorId());
        });
        updates.forEach(f -> {
            f.setModifier(req.getOperator().getOperatorName());
            f.setModifierId(req.getOperator().getOperatorId());
        });
        if (!inserts.isEmpty()) {
            baseMapper.insert(inserts);
        }
        if (!updates.isEmpty()) {
            baseMapper.updateById(updates);
        }
        return BatchUpsertDTO.builder().inserted(inserts.size()).updated(updates.size()).build();
    }

    @Override
    public IPage<FanDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        return page(PageConverter.toMybatis(req, Fan.class), req.toQueryWrapper())
                .convert(beanConverter::fromFan);
    }

    @Override
    public List<FanDTO> list(ListReq req) {
        QueryWrapper<Fan> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        return list(wrapper).stream().map(beanConverter::fromFan).toList();
    }
}

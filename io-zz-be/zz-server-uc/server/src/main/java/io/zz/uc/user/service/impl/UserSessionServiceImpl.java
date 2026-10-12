package io.zz.uc.user.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.uc.user.dao.UserSessionMapper;
import io.zz.uc.user.entity.UserSession;
import io.zz.uc.user.event.inner.UserEventCode;
import io.zz.uc.user.event.inner.payload.SessionUpsertedPayload;
import io.zz.uc.user.service.UserBeanConverter;
import io.zz.uc.user.service.UserSessionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserSessionServiceImpl extends ServiceImpl<UserSessionMapper, UserSession>
        implements UserSessionService {

    private final EventProducer eventProducer;
    private final UserBeanConverter userBeanConverter;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        UserSession userSession = req.getUserSession();
        Zssert.checkNonNull(userSession, "会话不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于判断是否有实际变更、以及事件 oldValue
        UserSessionDTO exist = Optional.ofNullable(userSession.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        boolean isChanged;
        if (userSession.getId() == null) {
            // 新增会话（登录流程写入）：登录信息必须完整
            Zssert.checkNonNull(userSession.getUserId(), "用户ID不能为空");
            Zssert.checkStringNotEmpty(userSession.getUsername(), "用户名不能为空");
            Zssert.checkNonNull(userSession.getLoginType(), "登录方式不能为空");
            if (userSession.getStatus() == null) {
                userSession.setStatus(UserSession.Status.LOGGED_IN);
            }
            userSession.setCreator(req.getOperator().getOperatorName());
            userSession.setCreatorId(req.getOperator().getOperatorId());
            userSession.setModifier(req.getOperator().getOperatorName());
            userSession.setModifierId(req.getOperator().getOperatorId());
            isChanged = true;
            save(userSession);
        } else {
            if (exist != null
                    && exist.getStatus() == UserSession.Status.LOGGED_IN
                    && userSession.getStatus() == UserSession.Status.LOGGED_OUT) {
                userSession.setLogoutTime(LocalDateTime.now());
            }
            // 更新（如强制退出、刷新）：除 id 外均为 null 时会出现 SQL 异常，需先判空
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(userSession, "id");
            userSession.setModifier(req.getOperator().getOperatorName());
            userSession.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(userSession);
        }

        UserSessionDTO upserted = list(ListReq.builder().id(userSession.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(UserEventCode.SESSION_UPSERTED,
                    SessionUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .session(upserted)
                .build();
    }

    @Override
    public IPage<UserSessionDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<UserSession> wrapper = req.toQueryWrapper();
        IPage<UserSession> page = page(PageConverter.toMybatis(req, UserSession.class), wrapper);
        return page.convert(userBeanConverter::fromUserSession);
    }

    @Override
    public List<UserSessionDTO> list(ListReq req) {
        QueryWrapper<UserSession> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));
        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(userBeanConverter::fromUserSession)
                .collect(Collectors.toList());
    }

    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        QueryWrapper<UserSession> wrapper = req.toQueryWrapper();
        return SimpleStatHelper.stat(UserSession.class, baseMapper, wrapper, req.getStat());
    }
}

package io.zz.agent.agent.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.agent.agent.dao.AgentUserMsgMapper;
import io.zz.agent.agent.dao.AgentUserSessionMapper;
import io.zz.agent.agent.entity.AgentUserMsg;
import io.zz.agent.agent.message.AgentMessage;
import io.zz.agent.agent.message.data.MediaContent;
import io.zz.agent.agent.message.data.MediaContent.MediaItem;
import io.zz.agent.agent.service.AgentBeanConverter;
import io.zz.agent.agent.service.AgentUserMsgService;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.dao.support.utils.BitMask;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AgentUserMsgServiceImpl extends ServiceImpl<AgentUserMsgMapper, AgentUserMsg> implements AgentUserMsgService {

    private final AgentBeanConverter beanConverter;
    private final AgentUserSessionMapper agentUserSessionMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        AgentUserMsg msg = req.getMsg();
        Zssert.checkNonNull(msg, "消息不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
        Zssert.checkNonNull(msg.getSessionId(), "会话不能为空");
        checkSession(msg.getSessionId());

        // 旧值：更新时校验消息存在与角色不可变
        AgentUserMsgDTO exist = Optional.ofNullable(msg.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream().findFirst().orElse(null))
                .orElse(null);

        if (msg.getId() == null) {
            Zssert.checkStringNotEmpty(msg.getRole(), ResultCode.INVALID_PARAMS, "消息角色不能为空");
            // 消息体规整：分片 type 按 mimeType 推导、丢弃无引用的脏分片，并据此刻画 HAS_MEDIA 特性位
            normalizeMsgs(msg);
            Zssert.check(!CollectionUtils.isEmpty(msg.getMsgs()),
                    ResultCode.INVALID_PARAMS, "消息体不能为空");
            msg.setCreator(req.getOperator().getOperatorName());
            msg.setCreatorId(req.getOperator().getOperatorId());
            save(msg);
        } else {
            Zssert.checkNonNull(exist, ResultCode.ENTITY_NOT_FOUND, "消息不存在");
            // 只允许改消息体：角色与归属不可修改
            Zssert.check(msg.getRole() == null || Objects.equals(exist.getRole(), msg.getRole()),
                    ResultCode.INVALID_PARAMS, "消息角色不能修改");
            Zssert.check(!CollectionUtils.isEmpty(msg.getMsgs()),
                    ResultCode.INVALID_PARAMS, "消息体不能为空");
            normalizeMsgs(msg);
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            Zssert.check(MybatisPlusHelper.nonNullContent(msg, "id"),
                    ResultCode.INVALID_PARAMS, "没有需要更新的字段");
            msg.setModifier(req.getOperator().getOperatorName());
            msg.setModifierId(req.getOperator().getOperatorId());
            updateById(msg);
        }

        return UpsertDTO.builder()
                .msg(list(ListReq.builder().id(msg.getId()).build())
                        .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException))
                .build();
    }

    /**
     * 旁路批量追加：会话归属只查一次，整批一次插入；失败只告警，绝不抛给对话链路。
     */
    @Override
    public void append(AppendReq req) {
        if (req == null || CollectionUtils.isEmpty(req.getMsgs())) {
            return;
        }
        try {
            Zssert.checkNonNull(req.getOperator(), "操作人不能为空");
            Set<Long> sessionIds = req.getMsgs().stream()
                    .filter(Objects::nonNull)
                    .map(AgentUserMsg::getSessionId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            Zssert.check(sessionIds.size() == 1, ResultCode.INVALID_PARAMS, "同批次消息必须属于同一会话");
            checkSession(sessionIds.iterator().next());

            List<AgentUserMsg> inserts = new ArrayList<>();
            for (AgentUserMsg msg : req.getMsgs()) {
                if (msg == null || !StringUtils.hasText(msg.getRole())) {
                    continue;
                }
                normalizeMsgs(msg);
                if (CollectionUtils.isEmpty(msg.getMsgs())) {
                    continue;
                }
                msg.setCreator(req.getOperator().getOperatorName());
                msg.setCreatorId(req.getOperator().getOperatorId());
                inserts.add(msg);
            }
            if (!inserts.isEmpty()) {
                baseMapper.insert(inserts);
            }
        } catch (Exception e) {
            log.warn("append agent user msg failed", e);
        }
    }

    @Override
    public IPage<AgentUserMsgDTO> page(PageReq req) {
        // 消息流水默认按 id 正序（即对话顺序），前端拿到后可直接从上到下渲染
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__ASC"));
        }
        QueryWrapper<AgentUserMsg> wrapper = req.toQueryWrapper();
        IPage<AgentUserMsg> page = page(PageConverter.toMybatis(req, AgentUserMsg.class), wrapper);
        return page.convert(beanConverter::fromAgentUserMsg);
    }

    @Override
    public List<AgentUserMsgDTO> list(ListReq req) {
        QueryWrapper<AgentUserMsg> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (CollectionUtils.isEmpty(req.getOrderByAsc())) {
            wrapper.lambda().orderByAsc(AgentUserMsg::getId);
        } else {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        return list(wrapper).stream()
                .map(beanConverter::fromAgentUserMsg)
                .collect(Collectors.toList());
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(AgentUserMsg.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 消息体规整（仅新增 / 追加时）：
     * <ol>
     *     <li>多模态分片的 {@code type} 一律按 {@code mimeType} 推导，调用方不用传；</li>
     *     <li>丢弃既无 {@code url} 又无 {@code fileId} 的脏分片（没有任何引用就没法渲染 / 复用）；
     *         分片被清空的 media 消息体一并丢弃；</li>
     *     <li>按是否还有分片设置 / 清除 {@link AgentUserMsg.Feature#HAS_MEDIA} 特性位，列表页可据此筛选。</li>
     * </ol>
     */
    private void normalizeMsgs(AgentUserMsg msg) {
        List<AgentMessage.Msg> src = Optional.ofNullable(msg.getMsgs()).orElse(List.of());
        boolean hasMedia = false;
        List<AgentMessage.Msg> normalized = new ArrayList<>(src.size());
        for (AgentMessage.Msg m : src) {
            if (m == null) {
                continue;
            }
            if (!(m.getContent() instanceof MediaContent mediaContent)) {
                normalized.add(m);
                continue;
            }
            List<MediaItem> items = Optional.ofNullable(mediaContent.getMedia()).orElse(List.of()).stream()
                    .filter(Objects::nonNull)
                    .map(item -> item.toBuilder()
                            .type(MediaItem.typeOf(item.getMimeType()))
                            .build())
                    // TODO 既无 url 又无 fileId 的分片没法回看，先丢弃；助手返回的「字节形态」媒体
                    //  （Resource，无 url/fileId）会被丢在这里，待接入对象存储上传后去掉该分支，
                    //  见 AgentChatMessageHelper#toMediaItem
                    .filter(item -> StringUtils.hasText(item.getUrl()) || StringUtils.hasText(item.getFileId()))
                    .collect(Collectors.toList());
            if (items.isEmpty()) {
                continue;
            }
            hasMedia = true;
            normalized.add(AgentMessage.Msg.builder()
                    .type(m.getType())
                    .mimeType(m.getMimeType())
                    .content(MediaContent.builder().media(items).build())
                    .build());
        }
        msg.setMsgs(normalized.isEmpty() ? null : normalized);

        Long feature = Optional.ofNullable(msg.getFeature()).orElse(0L);
        msg.setFeature(hasMedia
                ? BitMask.enableBits(feature, AgentUserMsg.Feature.HAS_MEDIA)
                : BitMask.disableBits(feature, AgentUserMsg.Feature.HAS_MEDIA));
    }

    /**
     * 校验会话存在：消息归属（agentId / accountId / threadId）全部挂在会话上，不在此冗余存储；
     * 只允许挂到真实存在的会话，避免产生孤儿消息。
     */
    private void checkSession(Long sessionId) {
        Zssert.checkNonNull(agentUserSessionMapper.selectById(sessionId),
                ResultCode.INVALID_PARAMS, "会话不存在");
    }
}

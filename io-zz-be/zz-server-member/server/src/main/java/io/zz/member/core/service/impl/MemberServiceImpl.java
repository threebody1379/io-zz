package io.zz.member.core.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import io.zz.member.category.dao.MemberCategoryMapper;
import io.zz.member.category.entity.MemberCategory;
import io.zz.member.core.dao.MemberMapper;
import io.zz.member.core.entity.Member;
import io.zz.member.core.event.inner.MemberEventCode;
import io.zz.member.core.event.inner.payload.MemberUpsertedPayload;
import io.zz.member.account.service.MemberAccountService;
import io.zz.member.core.service.BeanConverter;
import io.zz.member.core.service.MemberService;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.exception.ResultCode;
import io.zz.support.common.exception.Zssert;
import io.zz.support.common.web.WebOperator;
import io.zz.support.dao.support.converter.PageConverter;
import io.zz.support.dao.support.mysql.EntityColumnUtils;
import io.zz.support.dao.support.mysql.MybatisPlusHelper;
import io.zz.support.dao.support.mysql.SimpleStatHelper;
import io.zz.support.event.producer.EventProducer;
import io.zz.iam.account.AccountApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MemberServiceImpl extends ServiceImpl<MemberMapper, Member> implements MemberService {

    private final EventProducer eventProducer;
    private final BeanConverter beanConverter;
    private final MemberAccountService memberAccountService;
    private final AccountApi userApi;
    private final MemberCategoryMapper memberCategoryMapper;

    @Override
    @Transactional(rollbackFor = Throwable.class)
    public UpsertDTO upsert(UpsertReq req) {
        Member member = req.getMember();
        Zssert.checkNonNull(member, "会员不能为空");
        Zssert.checkNonNull(req.getOperator(), "操作人不能为空");

        // 旧值：用于事件 oldValue 与分类变更判断
        MemberDTO exist = Optional.ofNullable(member.getId())
                .map(e -> list(ListReq.builder().id(e).build()).stream()
                        .findFirst().orElse(null)).orElse(null);
        boolean categoryChanged = exist == null
                ? member.getCategoryId() != null
                : !Objects.equals(member.getCategoryId(), exist.getCategoryId());
        if (categoryChanged && member.getCategoryId() != null) {
            MemberCategory category = memberCategoryMapper.selectById(member.getCategoryId());
            Zssert.checkNonNull(category, ResultCode.INVALID_PARAMS, "会员分类不存在");
            Zssert.check(category.getStatus() == EnableEnum.ENABLE,
                    ResultCode.INVALID_PARAMS, "会员分类已禁用");
        }

        boolean isChanged;
        String rawPassword = null;
        if (member.getId() == null) {
            member.setCreator(req.getOperator().getOperatorName());
            member.setCreatorId(req.getOperator().getOperatorId());
            member.setModifier(req.getOperator().getOperatorName());
            member.setModifierId(req.getOperator().getOperatorId());
            if (member.getOrgId() == null) {
                member.setOrgId(req.getOperator().getOperatorOrgId());
                member.setOrgName(req.getOperator().getOperatorOrgName());
            }
            // 按需开通系统登录用户：先建账号再落库，确保 userId 与会员同一事务内可见；
            // 账号在 iam 侧独立提交，若后续 save 失败会残留账号，需人工清理（后台可再手动关联）
            if (BooleanUtils.isTrue(req.getCreateUser())) {
                AccountApi.UpsertResp created = createLoginUser(member, req.getAppId(), req.getOperator());
                member.setUserId(created.getAccount().getId());
                rawPassword = created.getRawPassword();
            }
            isChanged = true;
            save(member);
            // 新建会员同步初始化积分账户与余额账户（金额为 0，后续只能通过账户交易变更）
            memberAccountService.initAccounts(member.getId(), req.getOperator());
        } else {
            // XXX: 当 update 中除 id 外其他字段都是 null 时，会出现 sql 异常，需要避免这种情况
            boolean nonNullContent = MybatisPlusHelper.nonNullContent(member, "id");
            member.setModifier(req.getOperator().getOperatorName());
            member.setModifierId(req.getOperator().getOperatorId());
            isChanged = nonNullContent && updateById(member);
            // 显式置空：updateById 忽略 null 字段，按前端指定的属性名转列名后单独 update
            if (!CollectionUtils.isEmpty(req.getUpdateNullFields())) {
                UpdateWrapper<Member> nullUpdater = Wrappers.<Member>update().eq("id", member.getId());
                req.getUpdateNullFields().forEach(field ->
                        nullUpdater.set(EntityColumnUtils.columnOf(Member.class, field), null));
                isChanged = update(nullUpdater) || isChanged;
            }
        }

        MemberDTO upserted = list(ListReq.builder().id(member.getId()).build())
                .stream().findFirst().orElseThrow(ResultCode.INVALID_PARAMS::toException);
        if (isChanged) {
            eventProducer.send(MemberEventCode.MEMBER_UPSERTED,
                    MemberUpsertedPayload.builder()
                            .newValue(upserted)
                            .oldValue(exist)
                            .build());
        }
        return UpsertDTO.builder()
                .member(upserted)
                .rawPassword(rawPassword)
                .build();
    }

    /**
     * 在 iam 侧开通系统登录用户：用户名取会员手机号，密码留空由 iam 生成随机初始密码。
     * <p>
     * 所属应用由前端手动选择（{@code req.appId}），部门沿用操作人部门。
     */
    private AccountApi.UpsertResp createLoginUser(Member member, Long appId, WebOperator operator) {
        String phone = member.getPhone();
        Zssert.checkStringNotEmpty(phone, "创建系统登录用户时手机号不能为空");
        Zssert.checkNonNull(appId, "创建系统登录用户时请选择所属应用");
        AccountApi.UpsertResp resp = userApi.upsert(AccountApi.UpsertReq.builder()
                .accountName(phone)
                .phone(phone)
                .appId(appId)
                .status(EnableEnum.ENABLE)
                .build());
        Zssert.checkNonNull(resp == null ? null : resp.getAccount(), "创建系统登录账户失败：iam 未返回账户信息");
        return resp;
    }

    @Override
    public IPage<MemberDTO> page(PageReq req) {
        if (CollectionUtils.isEmpty(req.getSort())) {
            req.setSort(List.of("id__DESC"));
        }
        QueryWrapper<Member> wrapper = req.toQueryWrapper();
        IPage<Member> page = page(PageConverter.toMybatis(req, Member.class), wrapper);

        IPage<MemberDTO> res = page.convert(beanConverter::fromMember);
        if (page.getRecords().isEmpty()) {
            return res;
        }
        assemble(res.getRecords(), req);
        return res;
    }

    @Override
    public List<MemberDTO> list(ListReq req) {
        QueryWrapper<Member> wrapper = req.toQueryWrapper()
                .last("limit " + Optional.ofNullable(req.getLimitSize()).orElse(200));

        if (!CollectionUtils.isEmpty(req.getOrderByAsc())) {
            req.getOrderByAsc().forEach(e -> wrapper.lambda().orderByAsc(e));
        }
        List<MemberDTO> list = list(wrapper).stream()
                .map(beanConverter::fromMember)
                .collect(Collectors.toList());

        assemble(list, req);
        return list;
    }

    /**
     * 聚合统计：只读，不发事件、不带操作人
     */
    @Override
    public List<Map<String, Object>> stat(StatReq req) {
        return SimpleStatHelper.stat(Member.class, baseMapper, req.toQueryWrapper(), req.getStat());
    }

    /**
     * 按需回填关联用户信息：needUser=true 时用 userId 集合调 iam 批量查询，避免逐条远程调用。
     * <p>
     * iam 查询失败只降级为不回填（user 为 null），不影响会员主体数据返回。
     */
    private void assemble(List<MemberDTO> records, ListReq req) {
        if (!BooleanUtils.isTrue(req.getNeedUser()) || CollectionUtils.isEmpty(records)) {
            return;
        }
        Set<Long> userIds = records.stream()
                .map(MemberDTO::getUserId)
                .filter(id -> id != null && id > 0)
                .collect(Collectors.toSet());
        if (userIds.isEmpty()) {
            return;
        }

        Map<Long, AccountApi.AccountVO> userMap;
        try {
            List<AccountApi.AccountVO> users = userApi.list(AccountApi.ListByIdsReq.builder().ids(userIds).build());
            userMap = CollectionUtils.isEmpty(users) ? Map.of() : users.stream()
                    .filter(user -> user != null && user.getId() != null)
                    .collect(Collectors.toMap(AccountApi.AccountVO::getId, Function.identity(), (a, b) -> a));
        } catch (Exception e) {
            log.warn("回填关联用户信息失败，userIds={}", userIds, e);
            return;
        }

        records.forEach(record -> {
            if (record.getUserId() != null && record.getUserId() > 0) {
                record.setUser(userMap.get(record.getUserId()));
            }
        });
    }
}

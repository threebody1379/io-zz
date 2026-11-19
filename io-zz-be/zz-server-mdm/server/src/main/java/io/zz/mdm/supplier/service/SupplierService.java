package io.zz.mdm.supplier.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.foundation.entity.Address;
import io.zz.mdm.foundation.entity.Attachment;
import io.zz.mdm.foundation.entity.Bank;
import io.zz.mdm.foundation.entity.Contact;
import io.zz.mdm.foundation.entity.Log;
import io.zz.mdm.supplier.domain.Supplier;
import io.zz.mdm.supplier.domain.Supplier.SupplierType;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.*;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 供应商主档：page / list / detail / upsert；status 启停，不物理删除。
 * 联系人 / 银行账户 / 地址 / 附件作为子表在 upsert 中全量维护；tax_no 加密后仅支持等值过滤。
 */
public interface SupplierService {

    IPage<SupplierDTO> page(PageReq pageReq);

    List<SupplierDTO> list(ListReq listReq);

    UpsertDTO upsert(UpsertReq upsertReq);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        Long id;

        @CriteriaField(field = "id", operator = Operator.IN)
        Set<Long> ids;

        String code;

        @CriteriaField(field = "code", operator = Operator.LIKE)
        String codeLike;

        /** 税号精确匹配：加密列走 EncryptInterceptor 等值加密，不纳入 keyword */
        String taxNo;

        SupplierType supplierType;

        Long categoryId;

        EnableEnum status;

        /** 关键字：同时匹配 code / name / short_name（OR），不涉及加密列 */
        @CriteriaField(ignore = true)
        String keyword;

        /** 是否装配联系人 */
        @CriteriaField(ignore = true)
        Boolean needContacts;

        /** 是否装配银行账户 */
        @CriteriaField(ignore = true)
        Boolean needBanks;

        /** 是否装配地址 */
        @CriteriaField(ignore = true)
        Boolean needAddresses;

        /** 是否装配附件 */
        @CriteriaField(ignore = true)
        Boolean needAttachments;

        /** 是否装配变更日志（倒序，最多 10000 条） */
        @CriteriaField(ignore = true)
        Boolean needLogs;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Supplier, Long>> orderByAsc;

        public QueryWrapper<Supplier> toQueryWrapper() {
            QueryWrapper<Supplier> wrapper = QueryWrapperHelper.fromBean(this, Supplier.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Supplier::getCode, kw)
                        .or().like(Supplier::getName, kw)
                        .or().like(Supplier::getShortName, kw));
            }
            return wrapper;
        }
    }

    @Data
    class PageReq extends ListReq implements IPageReq {
        @CriteriaField(ignore = true)
        Integer page;

        @CriteriaField(ignore = true)
        Integer pageSize;

        @CriteriaField(ignore = true)
        List<String> sort;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        Supplier supplier;
        /** 联系人：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Contact> contacts;
        /** 银行账户：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Bank> banks;
        /** 地址：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Address> addresses;
        /** 附件：null 表示不修改，空列表表示清空，传入列表表示全量覆盖 */
        List<Attachment> attachments;
        /** 需要显式置空的实体属性名（如 categoryId / taxNo） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        /** 保存后的供应商：只回本次请求涉及且实际变更的子表，其余为 null（需要全量请调 /supplier/detail） */
        SupplierDTO supplier;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class SupplierDTO extends Supplier {
        private List<Contact> contacts;
        private List<Bank> banks;
        private List<Address> addresses;
        private List<Attachment> attachments;
        /** 变更日志：needLogs 为 true 时装配（倒序） */
        private List<Log> logs;
    }
}

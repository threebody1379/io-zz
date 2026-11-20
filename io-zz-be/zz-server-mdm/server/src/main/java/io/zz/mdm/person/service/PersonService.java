package io.zz.mdm.person.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Post;
import io.zz.mdm.person.domain.Person;
import io.zz.mdm.person.domain.Person.IdTypeEnum;
import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import io.zz.support.common.web.WebOperator;
import io.zz.support.common.web.req.IPageReq;
import io.zz.support.dao.support.mysql.QueryWrapperHelper;
import io.zz.support.dao.support.wrapper.CriteriaField;
import io.zz.support.dao.support.wrapper.Operator;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.experimental.SuperBuilder;
import org.apache.commons.lang3.StringUtils;

import java.util.List;
import java.util.Set;

/**
 * 人员主档：page / list / detail / upsert；status 启停，不物理删除。
 * 主表为扁平结构；多组织 / 多岗位以关联表承载，随 upsert 全量覆盖。
 * iam 账号仅存 person_id，人员信息统一由此提供。
 */
public interface PersonService {

    IPage<PersonDTO> page(PageReq pageReq);

    List<PersonDTO> list(ListReq listReq);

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

        @CriteriaField(field = "name", operator = Operator.LIKE)
        String nameLike;

        GenderEnum gender;

        IdTypeEnum idType;

        EnableEnum status;

        /** 所属组织过滤（任一匹配）：经 md_person_org 反查人员，多个取并集 */
        @CriteriaField(ignore = true)
        Set<Long> orgIds;

        /** 岗位过滤（任一匹配）：经 md_person_post 反查人员，多个取并集 */
        @CriteriaField(ignore = true)
        Set<Long> postIds;

        /** 关键字：同时匹配 code / name（OR），不涉及加密列 */
        @CriteriaField(ignore = true)
        String keyword;

        @CriteriaField(ignore = true)
        Integer limitSize;

        @CriteriaField(ignore = true)
        List<SFunction<Person, Long>> orderByAsc;

        public QueryWrapper<Person> toQueryWrapper() {
            QueryWrapper<Person> wrapper = QueryWrapperHelper.fromBean(this, Person.class);
            if (StringUtils.isNotBlank(keyword)) {
                String kw = keyword.trim();
                wrapper.lambda().and(w -> w.like(Person::getCode, kw).or().like(Person::getName, kw));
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
        Person person;
        /** 所属组织 ID：null 不修改，空列表清空，传入列表全量覆盖（按 priority 排序） */
        List<Long> orgIds;
        /** 岗位 ID：null 不修改，空列表清空，传入列表全量覆盖（按 priority 排序） */
        List<Long> postIds;
        /** 需要显式置空的实体属性名（Java 属性名，如 birthday / mobile） */
        List<String> updateNullFields;
        /** 由 Controller 从登录上下文注入 */
        WebOperator operator;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertDTO {
        PersonDTO person;
    }

    @Data
    @SuperBuilder
    @NoArgsConstructor
    @EqualsAndHashCode(callSuper = true)
    class PersonDTO extends Person {
        /** 所属组织（按 priority 升序，list / page / detail 批量装配） */
        private List<Org> orgs;

        /** 担任岗位（按 priority 升序，list / page / detail 批量装配） */
        private List<Post> posts;
    }
}

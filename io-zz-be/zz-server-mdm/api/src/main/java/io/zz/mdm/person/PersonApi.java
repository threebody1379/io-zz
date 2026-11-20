package io.zz.mdm.person;

import io.zz.support.common.enums.EnableEnum;
import io.zz.support.common.enums.GenderEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.HttpExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Set;

/**
 * 人员主数据对外契约：供 iam 在登录 / 用户查询时取人员基本信息及其组织、岗位。
 *
 * <p>只声明调用方需要的字段，响应中其余字段在反序列化时忽略；
 * 证件号等敏感字段不纳入本契约，避免跨服务传输。
 */
@HttpExchange("lb://mdm-server/person")
public interface PersonApi {

    /**
     * 按条件批量查询人员（含组织 / 岗位装配）
     */
    @PostExchange("/list")
    List<PersonVO> list(@RequestBody ListReq req);

    /**
     * 局部更新人员基本信息（仅传非空字段，null 不修改）
     */
    @PostExchange("/upsert")
    UpsertResp upsert(@RequestBody UpsertReq req);

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class ListReq {
        /** 人员ID集合 */
        private Set<Long> ids;
        /** 关键字：匹配人员编码 / 姓名 */
        private String keyword;
        /** 姓名模糊匹配 */
        private String nameLike;
        /** 性别过滤 */
        private GenderEnum gender;
        /** 所属组织ID过滤（任一匹配） */
        private Set<Long> orgIds;
        /** 返回条数上限，默认 200 */
        private Integer limitSize;
    }

    @Data
    class PersonVO {
        private Long id;
        private String code;
        private String name;
        private GenderEnum gender;
        private EnableEnum status;
        /** 所属组织（按 priority 升序） */
        private List<OrgVO> orgs;
        /** 担任岗位（按 priority 升序） */
        private List<PostVO> posts;
    }

    @Data
    class OrgVO {
        private Long id;
        private String code;
        private String name;
        private String orgType;
        private Long parentId;
    }

    @Data
    class PostVO {
        private Long id;
        private String code;
        private String name;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    class UpsertReq {
        /** 人员ID，必填（局部更新） */
        private Long id;
        private String name;
        private GenderEnum gender;
    }

    @Data
    class UpsertResp {
        private PersonVO person;
    }
}

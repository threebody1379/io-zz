package io.zz.mdm.org.service;

import io.zz.mdm.org.domain.Org;
import io.zz.mdm.org.domain.Post;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/** 组织域实体 → DTO 映射（一个 service 包只保留一个 BeanConverter）。 */
@Mapper(componentModel = "spring", implementationName = "OrgBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OrgService.OrgDTO fromOrg(Org org);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OrgService.OrgTreeNodeDTO orgToTree(OrgService.OrgDTO org);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PostService.PostDTO fromPost(Post post);
}

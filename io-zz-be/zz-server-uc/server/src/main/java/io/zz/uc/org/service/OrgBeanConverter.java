package io.zz.uc.org.service;

import io.zz.uc.org.entity.Org;
import io.zz.uc.org.entity.Post;
import io.zz.uc.org.entity.Tenant;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * org域 Bean转换器
 */
@Mapper(componentModel = "spring", implementationName = "OrgBeanConverterImpl")
public interface OrgBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OrgService.OrgDTO fromOrg(Org org);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    OrgService.OrgTreeNodeDTO orgToTree(Org org);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PostService.PostDTO fromPost(Post post);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    TenantService.TenantDTO fromTenant(Tenant tenant);
}

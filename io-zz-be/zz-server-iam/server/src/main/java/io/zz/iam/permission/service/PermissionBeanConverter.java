package io.zz.iam.permission.service;

import io.zz.iam.permission.entity.Resource;
import io.zz.iam.permission.entity.Role;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/**
 * permission域 Bean转换器
 */
@Mapper(componentModel = "spring", implementationName = "PermissionBeanConverterImpl")
public interface PermissionBeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    @Mapping(target = "children", ignore = true)
    ResourceService.ResourceDTO fromResource(Resource resource);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    @Mapping(target = "children", ignore = true)
    ResourceService.ResourceTreeNodeDTO resourceToTree(Resource resource);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    @Mapping(target = "children", ignore = true)
    RoleService.RoleDTO fromRole(Role role);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    @Mapping(target = "children", ignore = true)
    RoleService.RoleTreeNodeDTO roleToTree(Role role);
}

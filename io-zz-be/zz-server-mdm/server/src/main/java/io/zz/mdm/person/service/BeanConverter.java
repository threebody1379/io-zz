package io.zz.mdm.person.service;

import io.zz.mdm.person.domain.Person;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * 人员域唯一 BeanConverter：所有 Entity → DTO 映射集中在此。
 * implementationName 必须唯一，避免与其它域的 BeanConverterImpl 冲突。
 */
@Mapper(componentModel = "spring", implementationName = "PersonBeanConverterImpl")
public interface BeanConverter {

    @BeanMapping(builder = @Builder(disableBuilder = true))
    PersonService.PersonDTO fromPerson(Person person);

}

package io.zz.iam.agreement.service;

import io.zz.iam.agreement.entity.Agreement;
import io.zz.iam.agreement.entity.AgreementSignRecord;
import org.mapstruct.BeanMapping;
import org.mapstruct.Builder;
import org.mapstruct.Mapper;

/**
 * agreement域 Bean转换器
 */
@Mapper(componentModel = "spring", implementationName = "AgreementBeanConverterImpl")
public interface AgreementBeanConverter {

    /**
     * 必须禁用 builder 模式，否则 DTO 上的 @SuperBuilder 会让部分字段被静默跳过
     */
    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgreementService.AgreementDTO fromAgreement(Agreement agreement);

    @BeanMapping(builder = @Builder(disableBuilder = true))
    AgreementSignRecordService.SignRecordDTO fromSignRecord(AgreementSignRecord record);
}

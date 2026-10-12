package io.zz.infra.captcha.dao;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import io.zz.infra.captcha.entity.CaptchaRule;
import org.apache.ibatis.annotations.Mapper;

/**
 * 验证码规则表（captcha_rule）Mapper。
 * 单表 CRUD 直接用 BaseMapper 自带方法，不写 XML。
 */
@Mapper
public interface CaptchaRuleMapper extends BaseMapper<CaptchaRule> {
}

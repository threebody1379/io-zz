package io.zz.support.web.log;

import java.lang.annotation.*;

/**
 * 忽略请求日志annotation.
 * 默认所有的请求都会被通过拦截器拦截并打印日志信息.如果是敏感接口,或者文件流而不需要打印日志
 * 可以通过这个annotation来指定接口不需要打印.
 */
@Target({ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
public @interface ApiOplog {
    String name() default "";

    IgnoreType[] ignoreTypes() default {};
}
package io.zz.support.web.log;

import com.google.common.base.Stopwatch;
import com.google.common.collect.ImmutableSet;
import io.zz.support.common.cloud.OplogClient;
import io.zz.support.common.exception.BusinessException;
import io.zz.support.common.json.JsonUtil;
import io.zz.support.common.utils.TraceUtils;
import io.zz.support.common.cloud.vo.OplogVO;
import io.zz.support.common.web.context.ZzAccount;
import io.zz.support.web.config.WebProperties;
import io.zz.support.common.web.context.ZzContext;
import io.zz.support.web.utils.ClientIpUtils;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.AntPathMatcher;
import org.springframework.validation.BindingResult;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 统一打印日志(支持忽略此aop, 采用@IgnoreApiLog注解)
 * <p>
 * 除控制台日志外，还会把接口调用元数据组装为 {@link OplogVO} 交给 {@link OplogClient} 批量上报；
 * 上报器不存在（未启用 cloud 批量上报）或接口被忽略/排除时跳过上报。
 **/
@Aspect
@Slf4j
public class ApiLogAspect {
    private static final String IGNORE = "IGNORE";
    private final WebProperties.ApiLogProperties apiLogProperties;
    private final OplogClient oplogClient;

    @Builder
    public ApiLogAspect(WebProperties.ApiLogProperties apiLogProperties, OplogClient oplogClient) {
        this.apiLogProperties = Optional.ofNullable(apiLogProperties).orElse(new WebProperties.ApiLogProperties());
        this.oplogClient = oplogClient;
    }

    private static final Set<Class<?>> EXCLUDE_CLASSES = ImmutableSet.of(ServletRequest.class, ServletResponse.class,
            MultipartFile.class, BindingResult.class, ZzAccount.class);

    /**
     * 操作日志排除路径匹配器：排除项见 {@code io.zz.support.web.log.oplog-exclude-path-patterns}
     */
    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    @Pointcut("@annotation(org.springframework.web.bind.annotation.RequestMapping) " +
            "||@annotation(org.springframework.web.bind.annotation.PostMapping) " +
            "||@annotation(org.springframework.web.bind.annotation.DeleteMapping) " +
            "||@annotation(org.springframework.web.bind.annotation.PutMapping) " +
            "||@annotation(org.springframework.web.bind.annotation.GetMapping) ")
    public void pointCut() {
    }

    @Around("pointCut()")
    public Object doAround(ProceedingJoinPoint joinPoint) throws Throwable {
        //避免拦截非http请求. 如feign
        if (RequestContextHolder.getRequestAttributes() == null) {
            return joinPoint.proceed();
        }
        HttpServletRequest request = ((ServletRequestAttributes) RequestContextHolder.getRequestAttributes()).getRequest();
        Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();

        IgnoreApiConsoleLog consoleLogAnnotation = AnnotationUtils.findAnnotation(method, IgnoreApiConsoleLog.class);
        ApiOplog oplogAnnotation = AnnotationUtils.findAnnotation(method, ApiOplog.class);

        Set<IgnoreType> consoleLogIgnoreTypes = Optional.ofNullable(consoleLogAnnotation)
                .map(a -> IgnoreType.flat(a.types())).orElse(Set.of());
        Set<IgnoreType> oplogIgnoreTypes = Optional.ofNullable(oplogAnnotation)
                .map(a -> IgnoreType.flat(a.ignoreTypes())).orElse(Set.of());

        if (!BooleanUtils.isTrue(apiLogProperties.isConsoleEnabled())
                && !BooleanUtils.isTrue(apiLogProperties.isOplogEnabled())
                && IgnoreType.isSilent(oplogIgnoreTypes)
                && IgnoreType.isSilent(consoleLogIgnoreTypes)) {
            return joinPoint.proceed(joinPoint.getArgs());
        }

        Stopwatch stopwatch = Stopwatch.createStarted();
        LocalDateTime opTime = LocalDateTime.now();
        String requestLog = buildRequestLog(joinPoint, consoleLogIgnoreTypes, oplogIgnoreTypes);

        Object proceed;
        try {
            proceed = joinPoint.proceed(joinPoint.getArgs());
        } catch (BusinessException e) {
            //stein会收集error级别的异常并告警. 对BizException. 不期望收到告警邮件. 因此将BizException对应的日志级别调整为warn
            long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
            log.warn("api log, process error, caught BizException, url = {}, params = {}, time cost = {} ms, BizException:",
                    request.getRequestURI(), requestLog, elapsed, e);
            reportOplog(oplogAnnotation, request, method, requestLog, "BusinessException: " + e.getMessage(), elapsed, opTime, oplogIgnoreTypes);
            throw e;
        } catch (Exception e) {
            long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
            log.error("api log, process error, uncaught exception, url = {}, params = {}, time cost = {} ms, exception:",
                    request.getRequestURI(), requestLog, elapsed, e);
            reportOplog(oplogAnnotation, request, method, requestLog, "Exception: " + e.getMessage(), elapsed, opTime, oplogIgnoreTypes);
            throw e;
        } catch (Error error) {
            long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
            log.error("api log, process error, uncaught error, url = {}, params = {}, time cost = {} ms, error:",
                    request.getRequestURI(), requestLog, elapsed, error);
            reportOplog(oplogAnnotation, request, method, requestLog, "Error: " + error.getMessage(), elapsed, opTime, oplogIgnoreTypes);
            throw error;
        }

        String responseLog = buildResponseLog(proceed, consoleLogIgnoreTypes, oplogIgnoreTypes);

        long elapsed = stopwatch.elapsed(TimeUnit.MILLISECONDS);
        if (BooleanUtils.isTrue(apiLogProperties.isConsoleEnabled())
                && !IgnoreType.isSilent(consoleLogIgnoreTypes)) {
            log.info("api log, url = {}, params = {}, result = {}, time cost = {} ms",
                    request.getRequestURI(),
                    IgnoreType.isIgnoreRequest(consoleLogIgnoreTypes) ? IGNORE : requestLog,
                    IgnoreType.isIgnoreResponse(consoleLogIgnoreTypes) ? IGNORE : responseLog,
                    elapsed);
        }

        reportOplog(oplogAnnotation, request, method, requestLog, responseLog, elapsed, opTime, oplogIgnoreTypes);
        return proceed;
    }

    /**
     * 上报一条操作日志：成功与异常都上报（失败操作同样需要审计）。
     * <ul>
     *     <li>上报器不存在（未启用 cloud 批量上报）、oplog 关闭、被 {@link ApiOplog} 忽略、命中排除路径时直接跳过；</li>
     *     <li>上报过程异常只记 warn，绝不影响业务主流程。</li>
     * </ul>
     */
    private void reportOplog(ApiOplog oplogAnnotation,
                             HttpServletRequest request,
                             Method method,
                             String requestLog,
                             String responseLog,
                             long timeCost,
                             LocalDateTime opTime,
                             Set<IgnoreType> oplogIgnoreTypes) {
        if (oplogClient == null
                || BooleanUtils.isFalse(apiLogProperties.isOplogEnabled())
                || IgnoreType.isSilent(oplogIgnoreTypes)) {
            return;
        }
        String url = request.getRequestURI();
        if (isOplogExcluded(url)) {
            return;
        }
        OplogVO.OplogVOBuilder builder = OplogVO.builder()
                .traceId(TraceUtils.getTraceId())
                .name(Optional.ofNullable(oplogAnnotation).map(ApiOplog::name)
                        .orElseGet(() -> method.getDeclaringClass().getSimpleName() + "." + method.getName()))
                .handler(method.getDeclaringClass().getName() + "#" + method.getName())
                .url(url)
                .ip(ClientIpUtils.getClientIp(request))
                .req(IgnoreType.isIgnoreRequest(oplogIgnoreTypes) ? IGNORE : requestLog)
                .resp(IgnoreType.isIgnoreResponse(oplogIgnoreTypes) ? IGNORE : responseLog)
                .opTime(opTime)
                .timeCost(timeCost);
        ZzContext.getAccountOpt()
                .ifPresent(account -> {
                    builder.tenantId(account.getTenantId())
                            .operatorId(account.getAccountId())
                            .operatorName(account.getAccountName());
                });
        oplogClient.report(builder.build());

    }

    /**
     * 命中排除路径（默认 /page /list /detail 等查询类接口）时不上报操作日志。
     * 排除项形如 {@code /page}，同时按 {@code /**} 前缀补全匹配，以覆盖 {@code /oplog/page} 这类完整路径。
     */
    private boolean isOplogExcluded(String url) {
        return apiLogProperties.getOplogExcludePathPatterns().stream()
                .anyMatch(pattern -> PATH_MATCHER.match(pattern, url) || PATH_MATCHER.match("/**" + pattern, url));
    }


    private String buildRequestLog(ProceedingJoinPoint joinPoint,
                                   Set<IgnoreType> consoleLogIgnoreTypes,
                                   Set<IgnoreType> apiLogIgnoreTypes) {
        if (IgnoreType.isBothIgnoreRequest(consoleLogIgnoreTypes, apiLogIgnoreTypes)) {
            return IGNORE;
        }
        try {
            return StringUtils.left(JsonUtil.toPrettyJsonString(this.getBusinessArgs(joinPoint.getArgs())), apiLogProperties.getMaxRequestLength());
        } catch (Exception ex) {
            return "JSON ERROR";
        }
    }

    private String buildResponseLog(Object proceed,
                                    Set<IgnoreType> consoleLogIgnoreTypes,
                                    Set<IgnoreType> apiLogIgnoreTypes) {
        if (proceed == null || proceed.getClass().isAssignableFrom(Void.class)) {
            return StringUtils.EMPTY;
        }
        if (IgnoreType.isBothIgnoreResponse(consoleLogIgnoreTypes, apiLogIgnoreTypes)) {
            return IGNORE;
        }
        try {
            return StringUtils.left(JsonUtil.toPrettyJsonString(proceed), apiLogProperties.getMaxResponseLength());
        } catch (Exception ex) {
            return "JSON ERROR";
        }
    }

    protected List<Object> getBusinessArgs(Object[] args) {
        return Arrays.stream(args)
                .filter((p) ->
                        Objects.nonNull(p) && EXCLUDE_CLASSES.stream().noneMatch(clz -> clz.isAssignableFrom(p.getClass()))

                ).collect(Collectors.toList());
    }
}


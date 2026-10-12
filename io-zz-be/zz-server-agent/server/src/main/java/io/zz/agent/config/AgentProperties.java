package io.zz.agent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * agent 域配置，前缀 {@code io.zz.agent}。
 * <p>
 * 绑定示例见 {@code application.yml}：{@code io.zz.agent.skill.*} / {@code io.zz.agent.sandbox.*}。
 */
@Data
@Component
@ConfigurationProperties(prefix = AgentProperties.PREFIX)
public class AgentProperties {

    public static final String PREFIX = "io.zz.agent";

    /**
     * 技能（skill）子域。
     */
    private Skill skill = new Skill();

    /**
     * 沙箱子域。
     */
    private Sandbox sandbox = new Sandbox();

    /**
     * 技能子域配置。
     */
    @Data
    public static class Skill {

        /**
         * 用户上传 skill 压缩包的落地根目录，相对/绝对路径均可，缺省 ./data/skills。
         */
        private String uploadDir = "./data/skills";

        /**
         * 技能包合法性校验：解压后必须存在的文件名（包内任意层级匹配即可）。
         * 为空时仅校验"解压后非空"，不校验具体文件名。
         */
        private String requiredEntryFile = "SKILL.md";
    }

    /**
     * 沙箱子域配置：对应 agentscope runtime 的 {@code SandboxService}
     * （管理沙箱容器：本地 Docker 直连或远端管理服务）。
     */
    @Data
    public static class Sandbox {

        /**
         * 是否启用沙箱：关闭后不下发依赖沙箱的工具（如 run_python_code）。
         */
        private boolean enabled = true;

        /**
         * 远端沙箱管理服务地址（agentscope runtime sandbox manager）。
         * <p>
         * 配置后走远端模式，忽略 {@link #dockerHost} / {@link #dockerPort}；留空则本地直连 Docker。
         */
        private String baseUrl;

        /**
         * 远端模式的 Bearer Token。
         */
        private String bearerToken;

        /**
         * 本地 Docker 地址；podman 可用 {@code podman system service --time=0 tcp://0.0.0.0:2375} 暴露兼容 API。
         */
        private String dockerHost = "localhost";

        /**
         * 本地 Docker 端口。
         */
        private int dockerPort = 2375;

        /**
         * 沙箱容器名前缀。
         */
        private String containerPrefix = "zz-sandbox-";

        /**
         * 沙箱容器映射端口范围起点。
         */
        private int portRangeStart = 49152;

        /**
         * 沙箱容器映射端口范围终点。
         */
        private int portRangeEnd = 59152;

        /**
         * 是否把技能落地目录只读挂载进沙箱，且容器内路径与宿主机保持一致，
         * 从而 SKILL.md 里书写的绝对路径（含随包脚本）可直接在沙箱内执行。
         * <p>
         * 远端模式下宿主机文件系统不共享，此项自动跳过。
         */
        private boolean mountSkillDir = true;
    }
}

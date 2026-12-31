import type { Connect, Plugin, ProxyOptions, ViteDevServer } from 'vite';

import { defineConfig } from '@vben/vite-config';

import type { ServerResponse } from 'node:http';
import type http from 'node:http';

/**
 * 本地后端代理统一配置
 * @param prefix  请求前缀（如 /api/agent），重写时剥掉
 * @param target  后端服务地址（如 http://localhost:8093）
 * @returns vite 代理配置项
 * @description 三处后端共用同一套规则：
 *   - changeOrigin 改写 Host 指向后端；rewrite 剥掉前缀；
 *   - 同源代理下剥掉浏览器 Origin，避免下游 Spring 应用做 CORS 校验
 *     返 403 "Invalid CORS request"（iam/infra 当前放宽，剥掉亦无害，统一处理规避差异）
 */
function createServerProxy(prefix: string, target: string): ProxyOptions {
  return {
    changeOrigin: true,
    target,
    ws: true,
    rewrite: (path) => path.replace(new RegExp(`^${prefix}`), ''),
    configure(proxy) {
      proxy.on('proxyReq', (proxyReq: http.ClientRequest) => {
        proxyReq.removeHeader('origin');
      });
    },
  };
}

/**
 * 开发环境 RSS 订阅源转发中间件：GET /rss-proxy/?url=<urlencoded 源地址>
 * @description 浏览器直连外部订阅源会被 CORS 拦截，dev 期由 node 侧代抓（服务端请求不受同源策略限制），
 *   前端只需把 VITE_RSS_PROXY_PREFIX 配成 '/rss-proxy/?url='；
 *   仅允许 http/https 协议，生产环境请改用「网关反代」或「后端抓取接口」，勿开启此中间件。
 */
function rssDevProxyPlugin(): Plugin {
  return {
    name: 'rss-dev-proxy',
    configureServer(server: ViteDevServer) {
      server.middlewares.use(
        '/rss-proxy',
        async (req: Connect.IncomingMessage, res: ServerResponse) => {
        const target = new URL(
          req.url ?? '',
          'http://localhost',
        ).searchParams.get('url');
        if (!target) {
          res.statusCode = 400;
          res.end('missing param: url');
          return;
        }
        let parsed: URL;
        try {
          parsed = new URL(target);
        } catch {
          res.statusCode = 400;
          res.end('invalid url');
          return;
        }
        if (!['http:', 'https:'].includes(parsed.protocol)) {
          res.statusCode = 400;
          res.end('unsupported protocol');
          return;
        }
        try {
          const upstream = await fetch(parsed, {
            headers: {
              accept:
                'application/rss+xml, application/atom+xml, application/xml, text/xml, */*',
            },
            redirect: 'follow',
          });
          const contentType = upstream.headers.get('content-type');
          if (contentType) {
            res.setHeader('content-type', contentType);
          }
          res.statusCode = upstream.status;
          res.end(Buffer.from(await upstream.arrayBuffer()));
        } catch (error) {
          res.statusCode = 502;
          res.end(`rss proxy failed: ${(error as Error).message}`);
        }
      });
    },
  };
}

export default defineConfig(async () => {
  return {
    application: {},
    vite: {
      plugins: [rssDevProxyPlugin()],
      server: {
        proxy: {
          // 对接本地 iam-server 后端（iam 业务域，前缀 /api/iam）
          '/api/iam': createServerProxy('/api/iam', 'http://localhost:8092'),

          // 对接本地 infra-server 后端（infra 业务域，前缀 /api/infra）
          '/api/infra': createServerProxy('/api/infra', 'http://localhost:8091'),

          // 对接本地 agent-server 后端（agent 业务域，前缀 /api/agent）
          '/api/agent': createServerProxy('/api/agent', 'http://localhost:8093'),

          // 对接本地 flow-server 后端（流程业务域，前缀 /api/flow）
          '/api/flow': createServerProxy('/api/flow', 'http://localhost:8094'),

          // 对接本地 ecs-server 后端（电商业务域，前缀 /api/ecs）
          '/api/ecs': createServerProxy('/api/ecs', 'http://localhost:8095'),

          // 对接本地 report-server 后端（报表业务域，前缀 /api/report）
          '/api/report': createServerProxy('/api/report', 'http://localhost:8096'),

          // 对接本地 ticket-server 后端（工单系统业务域，前缀 /api/ticket）
          '/api/ticket': createServerProxy('/api/ticket', 'http://localhost:8097'),

          // 对接本地 mdm-server 后端（主数据业务域，前缀 /api/mdm）
          '/api/mdm': createServerProxy('/api/mdm', 'http://localhost:8098'),

          // 对接本地 wms-server 后端（仓储业务域，前缀 /api/wms）
          '/api/wms': createServerProxy('/api/wms', 'http://localhost:8099'),

          // 对接本地 member-server 后端（会员中心，前缀 /api/member）
          '/api/member': createServerProxy('/api/member', 'http://localhost:8100'),

          // 对接本地 sns-server 后端（SNS 业务域，前缀 /api/sns）
          '/api/sns': createServerProxy('/api/sns', 'http://localhost:8101'),
        },
      },
    },
  };
});

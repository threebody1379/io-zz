/**
 * 系统参数配置：配置主体（config）与配置项（config_value）分开维护，按服务名（servername）定位，
 * 业务服务经 get-if-changed 按水位增量拉取本地缓存。配置全局共享、仅面向后端服务，不区分租户。
 */
package io.zz.infra.config;

package cn.zhiqi;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.netflix.eureka.server.EnableEurekaServer;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Java 侧唯一业务进程。
 * 登录、权限、文档、会话都在这里；Eureka 注册中心也嵌在同一进程里，
 * 只为让 Python RAG 服务注册、让本进程按服务名发现它。
 */
@SpringBootApplication
@EnableEurekaServer
@EnableFeignClients
@EnableCaching
@EnableScheduling
public class ZhiqiApplication {
    public static void main(String[] args) {
        SpringApplication.run(ZhiqiApplication.class, args);
    }
}

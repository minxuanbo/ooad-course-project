package com.municipal.rbaccore.infrastructure.reactive;

import cn.edu.xmu.clonefactory.util.CloneFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.municipal.rbaccore.api.auth.vo.IdentityVO;
import com.municipal.rbaccore.api.auth.vo.MeVO;
import com.municipal.rbaccore.api.identity.vo.ApplicationIdentityVO;
import com.municipal.rbaccore.api.shared.ApiResponse;
import com.municipal.rbaccore.infrastructure.web.IdentityWebConfiguration;
import com.municipal.rbaccore.service.port.auth.ReactiveIdentityUseCase;
import com.municipal.rbaccore.service.port.audit.AuditEvent;
import com.municipal.rbaccore.service.port.audit.AuditWriter;
import com.municipal.rbaccore.service.port.error.BusinessException;
import com.municipal.rbaccore.service.port.error.PersonnelDataException;
import com.municipal.rbaccore.service.port.security.RbacCatalog;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeoutException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.codec.json.Jackson2JsonEncoder;
import org.springframework.http.server.reactive.HttpHandler;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.DefaultCorsProcessor;
import org.springframework.web.reactive.function.server.HandlerStrategies;
import org.springframework.web.reactive.function.server.RouterFunction;
import org.springframework.web.reactive.function.server.RouterFunctions;
import org.springframework.web.reactive.function.server.ServerRequest;
import org.springframework.web.reactive.function.server.ServerResponse;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;
import reactor.core.scheduler.Schedulers;

/** 共享契约的 WebFlux 路由、CORS 和错误输出，不触碰同步授权用例。 */
@RequiredArgsConstructor
public final class ReactiveIdentityHttp {
  private final ReactiveIdentityUseCase useCase;
  private final R2dbcIdentitySource source;
  private final List<String> origins;
  private final Duration timeout;
  private final AuditWriter audit;
  private final ObjectMapper mapper;
  private final MeterRegistry meters;

  /** 函数式路由使用产品 ObjectMapper 及各自的原响应外形。 */
  HttpHandler httpHandler() {
    RouterFunction<ServerResponse> routes = RouterFunctions.route()
        .GET(ReactiveIdentityRouting.MANAGEMENT, request -> handle(request, false))
        .GET(ReactiveIdentityRouting.EXTERNAL, request -> handle(request, true))
        .build();
    HandlerStrategies codecs = HandlerStrategies.builder()
        .codecs(settings -> settings.defaultCodecs().jackson2JsonEncoder(new Jackson2JsonEncoder(mapper)))
        .build();
    return RouterFunctions.toHttpHandler(routes, codecs);
  }

  /** 对已选 GET 一次记录路由及最终信号，超时取消正在进行的响应式数据访问。 */
  private Mono<ServerResponse> handle(ServerRequest request, boolean external) {
    HttpServletRequest http = ServerHttpRequestDecorator.getNativeRequest(request.exchange().getRequest());
    AuditContext context = new AuditContext(
        (String) http.getAttribute("requestId"), (String) http.getAttribute("auditClientIp"));
    String path = request.path();
    meters.counter("rbac.fullpower.reactive.requests", "path", path).increment();
    String token = request.headers().firstHeader(HttpHeaders.AUTHORIZATION);
    Mono<Object> result = external
        ? useCase.external(token, context).map(identity -> CloneFactory.copy((ApplicationIdentityVO) null, identity))
        : useCase.management(token, context).map(identity ->
            ApiResponse.success(new MeVO(CloneFactory.copy(new IdentityVO(), identity)), context.requestId));

    return (external ? cors(request) : Mono.just(true))
        .flatMap(allowed -> allowed
            ? result.flatMap(value -> ServerResponse.ok().contentType(MediaType.APPLICATION_JSON).bodyValue(value))
            : ServerResponse.status(403).contentType(MediaType.TEXT_PLAIN).bodyValue("Invalid CORS request"))
        .timeout(timeout)
        .doOnError(TimeoutException.class, error ->
            meters.counter("rbac.fullpower.reactive.timeouts", "path", path).increment())
        .onErrorResume(error -> errorResponse(error, path, context))
        .doFinally(signal -> {
          if (signal == SignalType.CANCEL) {
            meters.counter("rbac.fullpower.reactive.cancellations", "path", path).increment();
          }
        });
  }

  /** 动态入口来源通过 R2DBC 读取。现有 MVC 继续处理 OPTIONS 预检。 */
  private Mono<Boolean> cors(ServerRequest request) {
    String origin = request.headers().firstHeader(HttpHeaders.ORIGIN);
    if (origin == null) return Mono.just(true);
    Mono<List<String>> dynamic = origins.contains(origin) ? Mono.just(List.of())
        : source.activeEntryUrls().collectList();
    return dynamic.map(entries -> {
      List<String> allowed = new ArrayList<>(origins);
      for (String entry : entries) IdentityWebConfiguration.origin(entry).ifPresent(allowed::add);
      CorsConfiguration configuration = new CorsConfiguration();
      configuration.setAllowedOrigins(allowed);
      configuration.setAllowedMethods(List.of("GET", "POST"));
      configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
      configuration.setExposedHeaders(List.of("X-Request-Id"));
      configuration.setMaxAge(300L);
      return new DefaultCorsProcessor().process(configuration, request.exchange());
    });
  }

  /** 业务拒绝保留项目错误码。故障、超时和未知异常只返回稳定的 500。 */
  private Mono<ServerResponse> errorResponse(Throwable failure, String path, AuditContext context) {
    BusinessException business =
        failure instanceof BusinessException exception ? exception : PersonnelDataException.find(failure);
    int status = business == null ? 500 : business.getStatus();
    String code = business == null ? "INTERNAL_ERROR" : business.getCode();
    String message = business == null ? "服务器内部错误" : business.getMessage();
    Mono<Void> auditWrite = Mono.empty();
    String event = PersonnelDataException.CODE.equals(code) ? "DATA_INTEGRITY_REJECTED"
        : status == 401 ? "UNAUTHENTICATED" : status == 403 ? "REQUEST_DENIED" : null;
    if (event != null) {
      AuditEvent rejected = new AuditEvent(context.userId, context.username, event, false,
          context.requestId, code, "GET", path, status, context.system, context.clientIp);
      // 现行审计适配器为同步 MongoDB。连接与提交只在弹性工作线程执行。
      auditWrite = Mono.fromRunnable(() -> audit.record(rejected))
          .subscribeOn(Schedulers.boundedElastic()).then();
    }
    return auditWrite.then(ServerResponse.status(status).contentType(MediaType.APPLICATION_JSON)
        .bodyValue(new ApiResponse<>(code, message, null, context.requestId)));
  }

  /** 不依赖 Servlet ThreadLocal 的单请求审计上下文。 */
  private static final class AuditContext implements ReactiveIdentityUseCase.RequestIdentity {
    private final String requestId;
    private final String clientIp;
    private volatile Long userId;
    private volatile String username;
    private volatile String system = RbacCatalog.SYSTEM_CODE;

    /** 请求标识与来源由既有入口过滤器确认。 */
    AuditContext(String requestId, String clientIp) {
      this.requestId = requestId;
      this.clientIp = clientIp;
    }

    /** 只保存确认为当前启用账号的稳定标识。 */
    @Override
    public void actor(Long id, String account) {
      userId = id;
      username = account;
    }

    /** 沿原契约记录已通过应用状态检查的受众。 */
    @Override
    public void application(String code) {
      system = code;
    }
  }
}

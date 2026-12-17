package com.lastwill.ops.ai;

import com.lastwill.ops.config.AiProps;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * 调 opsllm 的客户端。所有失败都收敛成 Optional.empty()：
 * AI 服务没起、超时、返回格式不对，都不该让运维系统的接口报 500。
 */
@Component
public class AiClient {

    private static final Logger log = LoggerFactory.getLogger(AiClient.class);

    private final RestClient restClient;

    public AiClient(AiProps props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(props.getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    public Optional<AiDtos.QaResp> qa(String question, List<AiDtos.ChatTurn> history) {
        return post("/qa", new AiDtos.QaReq(question, null, history == null ? List.of() : history), AiDtos.QaResp.class);
    }

    public Optional<AiDtos.RcaResp> rca(List<AiDtos.Alarm> alarms, List<AiDtos.Link> links, int windowMinutes) {
        return post("/rca", new AiDtos.RcaReq(alarms, links, windowMinutes), AiDtos.RcaResp.class);
    }

    public Optional<AiDtos.InspectionSummaryResp> inspectionSummary(String facts, int periodHours) {
        return post("/inspection-summary", new AiDtos.InspectionSummaryReq(facts, periodHours),
                AiDtos.InspectionSummaryResp.class);
    }

    private <T> Optional<T> post(String path, Object body, Class<T> type) {
        try {
            T resp = restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(type);
            return Optional.ofNullable(resp);
        } catch (RuntimeException e) {
            log.warn("调用智能服务失败 {}：{}", path, e.getMessage());
            return Optional.empty();
        }
    }
}

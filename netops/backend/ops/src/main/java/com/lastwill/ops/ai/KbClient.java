package com.lastwill.ops.ai;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.config.AiProps;
import com.lastwill.ops.dto.KbDocDetailVo;
import com.lastwill.ops.dto.KbDocVo;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/** 知识库管理代理：读写 opsllm 语料文件，出错时把上游的状态码与提示翻成业务异常。 */
@Component
public class KbClient {

    private final RestClient restClient;
    private final JsonMapper mapper = JsonMapper.builder().build();

    public KbClient(AiProps props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(props.getConnectTimeoutMs()));
        factory.setReadTimeout(Duration.ofMillis(props.getReadTimeoutMs()));
        this.restClient = RestClient.builder()
                .baseUrl(props.getBaseUrl())
                .requestFactory(factory)
                .build();
    }

    public List<KbDocVo> list() {
        try {
            List<KbDocVo> list = restClient.get()
                    .uri("/kb/documents")
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<KbDocVo>>() {
                    });
            return list == null ? List.of() : list;
        } catch (RestClientResponseException e) {
            throw translate(e);
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    public KbDocDetailVo get(String name) {
        try {
            return restClient.get()
                    .uri(uri -> uri.path("/kb/documents/{name}").build(name))
                    .retrieve()
                    .body(KbDocDetailVo.class);
        } catch (RestClientResponseException e) {
            throw translate(e);
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    public KbDocDetailVo save(String name, String content) {
        try {
            return restClient.put()
                    .uri(uri -> uri.path("/kb/documents/{name}").build(name))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("content", content))
                    .retrieve()
                    .body(KbDocDetailVo.class);
        } catch (RestClientResponseException e) {
            throw translate(e);
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    public void delete(String name) {
        try {
            restClient.delete()
                    .uri(uri -> uri.path("/kb/documents/{name}").build(name))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException e) {
            throw translate(e);
        } catch (RuntimeException e) {
            throw unavailable();
        }
    }

    private BizException translate(RestClientResponseException e) {
        int status = e.getStatusCode().value();
        String message = null;
        try {
            JsonNode root = mapper.readTree(e.getResponseBodyAsString());
            JsonNode detail = root.get("detail");
            if (detail != null && detail.isTextual()) {
                message = detail.asText();
            }
        } catch (Exception ignored) {
            // 响应体不是 JSON 时退回通用提示
        }
        if (message == null || message.isBlank()) {
            message = status == 404 ? "知识库文档不存在" : "知识库服务拒绝了请求（" + status + "）";
        }
        return new BizException(status == 404 ? 404 : 400, message);
    }

    private static BizException unavailable() {
        return new BizException(503, "智能服务暂时不可用，请稍后重试");
    }
}
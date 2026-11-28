package com.xinpizhi.community.learning;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Value;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.util.Map;

@Component
public class WechatClient {
    private final String appid,secret;
    private final ObjectMapper json;
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
    public WechatClient(@Value("${app.wechat-app-id}") String appid,@Value("${app.wechat-app-secret}") String secret,ObjectMapper json) {this.appid=appid;this.secret=secret;this.json=json;}
    public String appid(){return appid;}
    public Map<String,Object> exchange(String code) {
        if(secret.isBlank())throw new ApiError(503,"AUTH_NOT_CONFIGURED","微信登录尚未配置");
        try {
            String query="appid="+enc(appid)+"&secret="+enc(secret)+"&js_code="+enc(code)+"&grant_type=authorization_code";
            var response=http.send(HttpRequest.newBuilder(URI.create("https://api.weixin.qq.com/sns/jscode2session?"+query)).timeout(Duration.ofSeconds(5)).GET().build(),HttpResponse.BodyHandlers.ofString());
            if(response.statusCode()!=200)throw new ApiError(503,"WECHAT_UNAVAILABLE","微信服务暂不可用");
            var node=json.readTree(response.body());
            if(!node.path("openid").isTextual()||node.path("openid").asText().isBlank()) {
                int err=node.path("errcode").asInt();
                if(err==40029||err==40163)throw new ApiError(400,"WECHAT_CODE_INVALID","登录凭证无效，请重新登录");
                throw new ApiError(503,"WECHAT_UNAVAILABLE","微信服务暂不可用");
            }
            return Documents.obj("openid",node.path("openid").asText(),"unionid",node.path("unionid").asText());
        } catch(ApiError e){throw e;} catch(InterruptedException e){Thread.currentThread().interrupt();throw new ApiError(503,"WECHAT_UNAVAILABLE","微信服务暂不可用");} catch(Exception e){throw new ApiError(503,"WECHAT_UNAVAILABLE","微信服务暂不可用");}
    }
    private String enc(String s){return URLEncoder.encode(s,java.nio.charset.StandardCharsets.UTF_8);}
}

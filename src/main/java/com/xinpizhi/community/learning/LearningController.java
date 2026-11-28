package com.xinpizhi.community.learning;
import com.xinpizhi.community.api.dto.ApiResponse;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.*;
@org.springframework.scheduling.annotation.EnableScheduling
@RestController
@RequestMapping("/api/v1")
public class LearningController {
 private final AuthService auth;private final StudyService study;
 public LearningController(AuthService auth,StudyService study){this.auth=auth;this.study=study;}
 @GetMapping("/agreements/current") public Object agreements(){return ApiResponse.success(auth.agreements());}
 @PostMapping("/auth/wechat/login") public Object login(@RequestBody Map<String,Object> body,HttpServletRequest request,HttpServletResponse response){response.setHeader("Cache-Control","no-store");auth.rateLimit(request.getRemoteAddr());return ApiResponse.success(auth.login(auth.exchange(body)));}
 @PostMapping("/auth/refresh") public Object refresh(@RequestBody Map<String,Object> body,HttpServletResponse response){response.setHeader("Cache-Control","no-store");return ApiResponse.success(auth.refresh(body));}
 @PostMapping("/auth/logout") public Object logout(@RequestHeader(value="Authorization",required=false) String token){auth.logout(token);return ApiResponse.success(null);}
 @RequestMapping(value={"/study/**","/users/me","/users/me/study-preference"},method={RequestMethod.GET,RequestMethod.POST,RequestMethod.PUT,RequestMethod.PATCH,RequestMethod.DELETE})
 public Object study(HttpServletRequest request,HttpServletResponse response,@RequestParam Map<String,Object> query,@RequestBody(required=false) Map<String,Object> body,@RequestHeader(value="Authorization",required=false) String token,@RequestHeader(value="Idempotency-Key",required=false) String idem){response.setHeader("Cache-Control","no-store");return ApiResponse.success(study.handle(request.getMethod(),request.getRequestURI().substring(request.getContextPath().length()+7),query,body==null?new LinkedHashMap<>():body,token,idem));}
}

package com.xinpizhi.community.learning;

import com.xinpizhi.community.api.dto.ApiResponse;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/community/posts")
public class CommunityController {
    private final CommunityService service;
    private final AuthService auth;
    public CommunityController(CommunityService service, AuthService auth) { this.service=service; this.auth=auth; }
    @GetMapping public Object list(@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.list(auth.user(token,false),page,pageSize)); }
    @GetMapping("/{id}") public Object detail(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.detail(id,auth.user(token,false))); }
    @PostMapping public Object create(@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.create(auth.user(token,true),body)); }
    @DeleteMapping("/{id}") public Object delete(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String token) { service.delete(id,auth.user(token,true)); return ApiResponse.success(null); }
    @PutMapping("/{id}/like") public Object like(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.like(id,auth.user(token,true),true)); }
    @DeleteMapping("/{id}/like") public Object unlike(@PathVariable String id,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.like(id,auth.user(token,true),false)); }
    @GetMapping("/{id}/comments") public Object comments(@PathVariable String id,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int pageSize) { return ApiResponse.success(service.comments(id,page,pageSize)); }
    @PostMapping("/{id}/comments") public Object comment(@PathVariable String id,@RequestBody Map<String,Object> body,@RequestHeader(value="Authorization",required=false) String token) { return ApiResponse.success(service.comment(id,auth.user(token,true),body)); }
}

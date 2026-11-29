package com.xinpizhi.community.learning;

import com.xinpizhi.community.api.dto.ApiResponse;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/community/images")
public class CommunityImageController {
    private final CommunityImages images;
    private final AuthService auth;
    public CommunityImageController(CommunityImages images,AuthService auth) { this.images=images; this.auth=auth; }
    @PostMapping(consumes="multipart/form-data")
    public Object upload(@RequestHeader(value="Authorization",required=false) String token,@RequestParam("file") MultipartFile file) { return ApiResponse.success(images.upload(auth.user(token,true),file)); }
    @GetMapping("/{id}") public Object read(@PathVariable String id) { return images.read(id); }
}

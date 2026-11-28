package com.xinpizhi.community.learning;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import java.util.*;
import java.security.*;
import java.time.Instant;
import static com.xinpizhi.community.learning.Documents.*;

@Service
public class AuthService {
    private final Documents db;
    private final WechatClient wechat;
    private final String terms,privacy,termsUrl,privacyUrl;
    public AuthService(Documents db,WechatClient wechat,@Value("${app.terms-version}") String terms,@Value("${app.privacy-version}") String privacy,@Value("${app.terms-url}") String termsUrl,@Value("${app.privacy-url}") String privacyUrl) {this.db=db;this.wechat=wechat;this.terms=terms;this.privacy=privacy;this.termsUrl=termsUrl;this.privacyUrl=privacyUrl;}
    public Map<String,Object> agreements(){return obj("termsVersion",terms,"privacyVersion",privacy,"termsUrl",termsUrl,"privacyUrl",privacyUrl);}
    public Map<String,Object> exchange(Map<String,Object> body) {
        Object consent=body.get("consent");
        if(!(consent instanceof Map<?,?> c)||!Boolean.TRUE.equals(c.get("accepted")))throw ApiError.bad("必须同意协议");
        if(!terms.equals(c.get("termsVersion"))||!privacy.equals(c.get("privacyVersion")))throw ApiError.conflict("AGREEMENT_UPDATED");
        return wechat.exchange(required(body,"code"));
    }
    @Transactional
    public void rateLimit(String ip) {
        db.lock();String key=hash(ip);long minute=Instant.now().getEpochSecond()/60;
        var rate=db.read("rate",key);int count=rate!=null&&Long.parseLong(rate.get("minute").toString())==minute?number(rate,"count",0):0;
        if(count>=30)throw new ApiError(429,"RATE_LIMITED","请求过于频繁");
        db.save("rate",key,obj("minute",minute,"count",count+1));
    }
    @Transactional
    public Map<String,Object> login(Map<String,Object> identity) {
        db.lock();String key=hash(wechat.appid()+":"+required(identity,"openid"));
        var user=db.read("identity",key);boolean fresh=user==null;
        if(fresh){user=obj("id",UUID.randomUUID().toString(),"nickname","微信用户","avatarUrl","","examCategoryIds",List.of(),"selectedCategoryId",null,"selectedSubjectId",null);db.save("identity",key,user);db.save("user",str(user,"id"),user);}
        else user=db.read("user",str(user,"id"));
        db.save("consent",UUID.randomUUID().toString(),obj("userId",user.get("id"),"termsVersion",terms,"privacyVersion",privacy,"acceptedAt",Instant.now().toString()));
        var tokens=issue(str(user,"id"),UUID.randomUUID().toString());tokens.put("user",user);tokens.put("isNewUser",fresh);return tokens;
    }
    private Map<String,Object> issue(String uid,String family) {
        String access=random(),refresh=random();long now=Instant.now().getEpochSecond();
        var session=obj("userId",uid,"accessHash",hash(access),"refreshHash",hash(refresh),"accessExpires",now+7200,"refreshExpires",now+2592000,"family",family,"revoked",false);
        db.save("auth",hash(access),session);db.save("refresh",hash(refresh),obj("accessHash",hash(access),"family",family,"expires",now+2592000,"consumed",false));
        return obj("accessToken",access,"expiresIn",7200,"refreshToken",refresh,"refreshExpiresIn",2592000);
    }
    @Transactional(noRollbackFor=ApiError.class)
    public Map<String,Object> refresh(Map<String,Object> body) {
        db.lock();String key=hash(required(body,"refreshToken"));var old=db.read("refresh",key);
        if(old==null||Long.parseLong(old.get("expires").toString())<=Instant.now().getEpochSecond())throw unauthorized();
        if(Boolean.TRUE.equals(old.get("consumed"))){revoke(str(old,"family"));throw unauthorized();}
        var session=db.read("auth",str(old,"accessHash"));if(session==null||Boolean.TRUE.equals(session.get("revoked")))throw unauthorized();
        old.put("consumed",true);db.save("refresh",key,old);session.put("revoked",true);db.save("auth",str(old,"accessHash"),session);
        return issue(str(session,"userId"),str(old,"family"));
    }
    public String user(String header,boolean required) {
        if(header==null||header.isBlank()){if(required)throw unauthorized();return null;}
        if(!header.startsWith("Bearer "))throw unauthorized();
        var session=db.read("auth",hash(header.substring(7)));
        if(session==null||Boolean.TRUE.equals(session.get("revoked")))throw unauthorized();
        if(Long.parseLong(session.get("accessExpires").toString())<=Instant.now().getEpochSecond())throw new ApiError(401,"TOKEN_EXPIRED","登录已过期");
        return str(session,"userId");
    }
    @Transactional
    public void logout(String header){db.lock();user(header,true);var session=db.read("auth",hash(header.substring(7)));revoke(str(session,"family"));}
    private void revoke(String family){for(var s:db.all("auth"))if(family.equals(s.get("family"))){s.put("revoked",true);db.save("auth",str(s,"accessHash"),s);}}
    private static ApiError unauthorized(){return new ApiError(401,"UNAUTHORIZED","请登录后重试");}
    private static String random(){byte[] b=new byte[32];new SecureRandom().nextBytes(b);return Base64.getUrlEncoder().withoutPadding().encodeToString(b);}
    public static String hash(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}

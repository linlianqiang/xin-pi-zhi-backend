package com.xinpizhi.community.learning;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
import static com.xinpizhi.community.learning.Documents.*;

@Service
@Transactional
public class CommunityService {
    private final Documents db;
    private final CommunityImages images;
    public CommunityService(Documents db,CommunityImages images) { this.db=db; this.images=images; }
    private Map<String,Object> post(String id) { var p=db.read("community-post",id); if(p==null)throw ApiError.missing(); return p; }
    private String content(Map<String,Object> body,int max,List<?> attachments) {
        Object raw=body.getOrDefault("content","");
        if(!(raw instanceof String value)||value.length()>max)throw ApiError.bad("content 格式或长度不合法");
        if(value.isBlank()&&attachments.isEmpty())throw ApiError.bad("文字和图片不能同时为空");
        return value.trim();
    }
    private String text(Map<String,Object> body,String key,int max) { Object value=body.get(key); if(!(value instanceof String s)||s.isBlank()||s.length()>max)throw ApiError.bad(key+" 必填且长度不能超过 "+max); return s.trim(); }
    private Map<String,Object> author(String uid) { var u=db.read("user",uid); return obj("id",uid,"nickname",u==null?"用户":u.get("nickname"),"avatarUrl",u==null?"":u.get("avatarUrl"),"examCategoryIds",u==null?List.of():u.get("examCategoryIds")); }
    private List<Map<String,Object>> related(String ns,String id) { return db.all(ns).stream().filter(x->id.equals(x.get("postId"))).sorted(Comparator.comparing(x->str(x,"createdAt"))).toList(); }
    private Map<String,Object> view(Map<String,Object> p,String uid) { var result=new LinkedHashMap<>(p); String id=str(p,"id"); var comments=related("community-comment",id); result.putIfAbsent("images",List.of()); result.put("author",author(str(p,"userId"))); result.put("commentCount",comments.size()); result.put("likeCount",related("community-like",id).size()); result.put("liked",uid!=null&&db.read("community-like",id+":"+uid)!=null); result.put("previewComments",comments.stream().limit(2).map(this::commentView).toList()); return result; }
    private Map<String,Object> commentView(Map<String,Object> c) { var result=new LinkedHashMap<>(c); result.putIfAbsent("images",List.of()); result.put("author",author(str(c,"userId"))); result.putIfAbsent("parentCommentId",null); result.put("canReply",c.get("parentCommentId")==null); return result; }
    private Map<String,Object> page(List<Map<String,Object>> rows,int page,int size) { if(page<1||size<1||size>100)throw ApiError.bad("page 必须大于零，pageSize 为 1 至 100"); long start=(long)(page-1)*size; return obj("items",rows.subList((int)Math.min(start,rows.size()),(int)Math.min(start+size,rows.size())),"total",rows.size(),"page",page,"pageSize",size); }
    public Object list(String uid,int page,int size) { return page(db.all("community-post").stream().sorted(Comparator.<Map<String,Object>,String>comparing(p->str(p,"createdAt")).reversed()).map(p->view(p,uid)).toList(),page,size); }
    public Object detail(String id,String uid) { return view(post(id),uid); }
    public Object create(String uid,Map<String,Object> body) { var attachments=images.resolve(uid,body.get("imageIds"),9); String content=content(body,5000,attachments); Object tags=body.getOrDefault("tags",List.of()); if(!(tags instanceof List<?> list)||list.size()>5||list.stream().anyMatch(t->!(t instanceof String s)||s.isBlank()||s.length()>20))throw ApiError.bad("tags 最多五个，每个 1 至 20 字"); db.lock(); String id=UUID.randomUUID().toString(); var p=obj("id",id,"userId",uid,"content",content,"images",attachments,"tags",tags,"createdAt",Instant.now().toString()); db.save("community-post",id,p); return view(p,uid); }
    public void delete(String id,String uid) { db.lock(); var p=post(id); if(!uid.equals(p.get("userId")))throw new ApiError(403,"FORBIDDEN","只能删除自己的动态"); for(String ns:List.of("community-comment","community-like"))for(var row:related(ns,id))db.delete(ns,str(row,"id")); db.delete("community-post",id); }
    public Object like(String id,String uid,boolean enabled) { db.lock(); post(id); String key=id+":"+uid; if(enabled)db.save("community-like",key,obj("id",key,"postId",id,"userId",uid)); else db.delete("community-like",key); return obj("liked",enabled,"likeCount",related("community-like",id).size()); }
    public Object comments(String id,int page,int size) { post(id); return page(related("community-comment",id).stream().map(this::commentView).toList(),page,size); }
    public Object comment(String id,String uid,Map<String,Object> body) {
        var attachments=images.resolve(uid,body.get("imageIds"),3);
        String content=content(body,1000,attachments);
        Object parentValue=body.get("parentCommentId");
        String parentId=null;
        if(parentValue!=null) {
            if(!(parentValue instanceof String value)||value.isBlank()||value.length()>128)
                throw ApiError.bad("parentCommentId 必须为非空评论 ID");
            parentId=value.trim();
        }
        db.lock();
        post(id);
        if(parentId!=null) {
            var parent=db.read("community-comment",parentId);
            if(parent==null||!id.equals(parent.get("postId")))throw ApiError.missing();
            if(parent.get("parentCommentId")!=null)
                throw new ApiError(400,"COMMENT_REPLY_DEPTH_EXCEEDED","只能回复一级评论，不能回复二级评论");
        }
        String cid=UUID.randomUUID().toString();
        var c=obj("id",cid,"postId",id,"userId",uid,"content",content,
                "images",attachments,"parentCommentId",parentId,"createdAt",Instant.now().toString());
        db.save("community-comment",cid,c);
        return commentView(c);
    }
}

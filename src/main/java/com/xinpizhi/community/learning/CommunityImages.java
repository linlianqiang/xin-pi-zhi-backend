package com.xinpizhi.community.learning;

import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.imageio.ImageIO;
import java.nio.file.*;
import java.util.*;
import static com.xinpizhi.community.learning.Documents.*;

@Service
public class CommunityImages {
    private final Documents db;
    private final Path directory;
    public CommunityImages(Documents db,@Value("${app.image-directory:data/community-images}") String directory) { this.db=db; this.directory=Path.of(directory); }
    @Transactional
    public Map<String,Object> upload(String uid,MultipartFile file) {
        if(file.isEmpty()||file.getSize()>5*1024*1024)throw ApiError.bad("图片必须为 1 字节至 5 MB");
        try(var input=ImageIO.createImageInputStream(file.getInputStream())) {
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext())throw ApiError.bad("仅支持 JPEG、PNG 图片");
            var reader=readers.next();
            try {
                String format=reader.getFormatName().toLowerCase(Locale.ROOT);
                if(!Set.of("jpeg","png").contains(format))throw ApiError.bad("仅支持 JPEG、PNG 图片");
                reader.setInput(input);
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1||height<1||(long)width*height>20000000)throw ApiError.bad("图片不能超过 2000 万像素");
                var decoded=reader.read(0);
                String id=UUID.randomUUID().toString();
                Files.createDirectories(directory);
                Path target=directory.resolve(id);
                if(!ImageIO.write(decoded,format,target.toFile()))throw new java.io.IOException("Image encoding failed");
                var metadata=obj("id",id,"userId",uid,"url","/api/v1/community/images/"+id,"width",width,"height",height,"contentType",format.equals("png")?"image/png":"image/jpeg");
                db.save("community-image",id,metadata);
                return publicView(metadata);
            } finally { reader.dispose(); }
        } catch(java.io.IOException e) { throw ApiError.bad("图片无法读取或保存"); }
    }
    private Map<String,Object> publicView(Map<String,Object> row) { return obj("id",row.get("id"),"url",row.get("url"),"width",row.get("width"),"height",row.get("height")); }
    public List<Map<String,Object>> resolve(String uid,Object value,int max) {
        if(value==null)return List.of();
        if(!(value instanceof List<?> ids)||ids.size()>max)throw ApiError.bad("imageIds 最多 "+max+" 张");
        var result=new ArrayList<Map<String,Object>>(); var seen=new HashSet<String>();
        for(Object item:ids) {
            if(!(item instanceof String id)||!seen.add(id))throw ApiError.bad("图片 ID 不合法或重复");
            var row=db.read("community-image",id);
            if(row==null||!uid.equals(row.get("userId")))throw ApiError.bad("图片不存在或不属于当前用户");
            result.add(publicView(row));
        }
        return result;
    }
    public org.springframework.http.ResponseEntity<byte[]> read(String id) {
        var row=db.read("community-image",id); if(row==null)throw ApiError.missing();
        try { return org.springframework.http.ResponseEntity.ok().header("X-Content-Type-Options","nosniff").contentType(org.springframework.http.MediaType.parseMediaType(str(row,"contentType"))).body(Files.readAllBytes(directory.resolve(str(row,"id")))) ; }
        catch(java.io.IOException e) { throw ApiError.missing(); }
    }
}

package com.xinpizhi.community.api.exception;

import com.xinpizhi.community.api.dto.ApiResponse;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(com.xinpizhi.community.learning.ApiError.class)
    public ResponseEntity<Object> handleApi(com.xinpizhi.community.learning.ApiError e) {
        var builder = ResponseEntity.status(e.status);
        if (e.status == 429) builder.header("Retry-After", "60");
        return builder.body(com.xinpizhi.community.learning.Documents.obj("success",false,"data",null,"message",e.getMessage(),"code",e.code,"traceId",java.util.UUID.randomUUID().toString()));
    }
    @ExceptionHandler({org.springframework.http.converter.HttpMessageNotReadableException.class, org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<Object> malformed(Exception e) { return handleApi(com.xinpizhi.community.learning.ApiError.bad("请求格式不合法")); }


    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Object> handleInvalidArguments(MethodArgumentNotValidException exception) {
        String message = exception.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining("; "));
        return handleApi(com.xinpizhi.community.learning.ApiError.bad(message));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<Object> handleMethodValidation(HandlerMethodValidationException exception) {
        return handleApi(com.xinpizhi.community.learning.ApiError.bad("请求参数不合法"));
    }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Object> tooLarge(Exception e) { return handleApi(new com.xinpizhi.community.learning.ApiError(413,"IMAGE_TOO_LARGE","图片不能超过 5 MB")); }
    @ExceptionHandler({org.springframework.web.multipart.support.MissingServletRequestPartException.class,org.springframework.web.HttpMediaTypeNotSupportedException.class})
    public ResponseEntity<Object> uploadFormat(Exception e) { return handleApi(com.xinpizhi.community.learning.ApiError.bad("请使用 multipart/form-data，文件字段为 file")); }
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<Object> notFound(Exception e) { return handleApi(com.xinpizhi.community.learning.ApiError.missing()); }
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception exception) {
        return handleApi(new com.xinpizhi.community.learning.ApiError(500,"INTERNAL_ERROR","服务器内部错误"));
    }
}
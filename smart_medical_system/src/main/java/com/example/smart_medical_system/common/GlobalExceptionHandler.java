package com.example.smart_medical_system.common;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.exceptions.TooManyResultsException;
import org.mybatis.spring.MyBatisSystemException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;

import java.util.stream.Collectors;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：根据 ErrorCode 中的 HTTP 状态返回
     */
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<?>> handleBusinessException(BusinessException e, HttpServletRequest request) {
        log.warn("[BusinessException] uri={} | code={} | message={}",
                request.getRequestURI(), e.getCode(), e.getMessage());
        ErrorCode errorCode = resolveErrorCode(e.getCode());
        return ResponseEntity.status(errorCode.getHttpStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail(e.getCode(), e.getMessage()));
    }

    /**
     * Sa-Token：未登录 / Token 过期 / 被踢下线（返回标准 HTTP 401）
     */
    @ExceptionHandler(NotLoginException.class)
    public ResponseEntity<Result<?>> handleNotLoginException(NotLoginException e, HttpServletRequest request) {
        log.warn("[NotLoginException] uri={} | type={} | message={}",
                request.getRequestURI(), e.getType(), e.getMessage());
        String msg = switch (e.getType()) {
            case NotLoginException.TOKEN_TIMEOUT, NotLoginException.TOKEN_FREEZE -> "登录已过期，请重新登录";
            case NotLoginException.BE_REPLACED -> "账号已在其他设备登录，请重新登录";
            case NotLoginException.KICK_OUT -> "账号已被强制下线，请重新登录";
            default -> ErrorCode.UNAUTHORIZED.getMessage();
        };
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(Result.fail(ErrorCode.UNAUTHORIZED.getCode(), msg));
    }

    /**
     * Sa-Token：角色或权限不足（返回标准 HTTP 403）
     */
    @ExceptionHandler({NotRoleException.class, NotPermissionException.class})
    public ResponseEntity<Result<?>> handleForbiddenException(Exception e, HttpServletRequest request) {
        log.warn("[ForbiddenException] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(Result.fail(ErrorCode.FORBIDDEN.getCode(), ErrorCode.FORBIDDEN.getMessage()));
    }

    /**
     * 参数校验失败（@Valid @RequestBody）
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<?>> handleMethodArgumentNotValid(MethodArgumentNotValidException e, HttpServletRequest request) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(FieldError::getDefaultMessage)
                .collect(Collectors.joining(", "));
        log.warn("[MethodArgumentNotValidException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 参数绑定失败（如 @ModelAttribute、表单提交字段类型不匹配）
     */
    @ExceptionHandler(BindException.class)
    public ResponseEntity<Result<?>> handleBindException(BindException e, HttpServletRequest request) {
        String msg = e.getFieldErrors().stream()
                .map(error -> error.getField() + ":" + error.getDefaultMessage())
                .collect(Collectors.joining(", "));
        log.warn("[BindException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 参数校验失败（@RequestParam / @PathVariable 上的 @NotBlank 等）
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<?>> handleConstraintViolation(ConstraintViolationException e, HttpServletRequest request) {
        String msg = e.getConstraintViolations().stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.joining(", "));
        log.warn("[ConstraintViolationException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 缺少必要请求参数
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<?>> handleMissingParam(MissingServletRequestParameterException e, HttpServletRequest request) {
        String msg = "缺少必要参数：" + e.getParameterName();
        log.warn("[MissingServletRequestParameterException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 缺少上传文件分片
     */
    @ExceptionHandler(MissingServletRequestPartException.class)
    public ResponseEntity<Result<?>> handleMissingPart(MissingServletRequestPartException e, HttpServletRequest request) {
        String msg = "请上传必要的文件参数：" + e.getRequestPartName();
        log.warn("[MissingServletRequestPartException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 上传文件超出大小限制
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<Result<?>> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException e, HttpServletRequest request) {
        log.warn("[MaxUploadSizeExceededException] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "上传文件大小超出限制"));
    }

    /**
     * 参数类型不匹配（如 Long 参数传了字符串）
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<?>> handleTypeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        String msg = "参数类型错误：" + e.getName();
        log.warn("[MethodArgumentTypeMismatchException] uri={} | message={}", request.getRequestURI(), msg);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), msg));
    }

    /**
     * 请求体无法解析（JSON 格式错误等）
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<?>> handleNotReadable(HttpMessageNotReadableException e, HttpServletRequest request) {
        log.warn("[HttpMessageNotReadableException] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(Result.fail(ErrorCode.BAD_REQUEST.getCode(), "请求体格式错误"));
    }

    /**
     * 404
     */
    @ExceptionHandler(NoHandlerFoundException.class)
    public ResponseEntity<Result<?>> handleNoHandlerFound(NoHandlerFoundException e, HttpServletRequest request) {
        log.warn("[NoHandlerFoundException] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.fail(ErrorCode.NOT_FOUND.getCode(), "接口不存在"));
    }

    /**
     * 数据库唯一约束冲突 / 外键冲突
     */
    @ExceptionHandler({DuplicateKeyException.class, DataIntegrityViolationException.class})
    public ResponseEntity<Result<?>> handleDataIntegrityViolation(Exception e, HttpServletRequest request) {
        log.warn("[DataIntegrityViolation] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Result.fail(ErrorCode.CONFLICT.getCode(), "数据冲突，请检查是否存在重复记录"));
    }

    /**
     * MyBatis 期望返回一条但查到了多条（脏数据场景）
     */
    @ExceptionHandler(TooManyResultsException.class)
    public ResponseEntity<Result<?>> handleTooManyResults(TooManyResultsException e, HttpServletRequest request) {
        log.error("[TooManyResultsException] uri={} | message={}", request.getRequestURI(), e.getMessage());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(ErrorCode.INTERNAL_ERROR.getCode(),
                        "数据异常：存在重复记录，请联系管理员处理"));
    }

    /**
     * MyBatisSystemException 通常包装了 TooManyResultsException 等底层异常
     */
    @ExceptionHandler(MyBatisSystemException.class)
    public ResponseEntity<Result<?>> handleMyBatisSystemException(MyBatisSystemException e, HttpServletRequest request) {
        Throwable cause = e.getCause();
        if (cause instanceof TooManyResultsException) {
            return handleTooManyResults((TooManyResultsException) cause, request);
        }
        log.error("[MyBatisSystemException] uri={}", request.getRequestURI(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.fail(ErrorCode.INTERNAL_ERROR.getCode(), ErrorCode.INTERNAL_ERROR.getMessage()));
    }

    /**
     * SSE 异步请求超时或客户端主动断开：响应已提交为 text/event-stream，静默结束避免二次写 JSON 报转换错误
     */
    @ExceptionHandler({AsyncRequestTimeoutException.class, AsyncRequestNotUsableException.class})
    public ResponseEntity<Void> handleAsyncStreamException(Exception e, HttpServletRequest request) {
        log.info("[AsyncStreamEnded] uri={} | class={} | message={}",
                request.getRequestURI(), e.getClass().getSimpleName(), e.getMessage());
        return null;
    }

    /**
     * 兜底异常：生产环境不暴露堆栈和内部信息
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<?>> handleException(Exception e,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        if (response != null && response.isCommitted()) {
            log.info("[CommittedResponseException] uri={} | class={} | message={}",
                    request.getRequestURI(), e.getClass().getSimpleName(), e.getMessage());
            return null;
        }
        log.error("[UnexpectedException] uri={} | class={} | message={}",
                request.getRequestURI(), e.getClass().getName(), e.getMessage(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Result.fail(ErrorCode.INTERNAL_ERROR.getCode(), ErrorCode.INTERNAL_ERROR.getMessage()));
    }

    /**
     * 根据 code 反查 ErrorCode；找不到时按 HTTP 状态兜底
     */
    private ErrorCode resolveErrorCode(int code) {
        for (ErrorCode value : ErrorCode.values()) {
            if (value.getCode() == code) {
                return value;
            }
        }
        return ErrorCode.INTERNAL_ERROR;
    }
}

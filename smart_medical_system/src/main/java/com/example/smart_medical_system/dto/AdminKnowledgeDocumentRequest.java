package com.example.smart_medical_system.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AdminKnowledgeDocumentRequest {
    @NotBlank(message = "文档标题不能为空")
    @Size(max = 200, message = "文档标题长度不能超过200字符")
    private String title;

    @NotBlank(message = "文档分类不能为空")
    private String category;

    @Size(max = 200, message = "来源标识长度不能超过200字符")
    private String source;

    @NotBlank(message = "文档内容不能为空")
    private String content;

    /** 0-停用 1-启用，默认 1 */
    private Integer status;
}

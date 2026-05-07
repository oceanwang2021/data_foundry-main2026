package com.huatai.datafoundry.agent.agent.interfaces.web.dto;

public class ApiSuccessResponse<T> {
  private boolean success;
  private T data;

  public static <T> ApiSuccessResponse<T> success(T data) {
    ApiSuccessResponse<T> response = new ApiSuccessResponse<T>();
    response.setSuccess(true);
    response.setData(data);
    return response;
  }

  public boolean isSuccess() {
    return success;
  }

  public void setSuccess(boolean success) {
    this.success = success;
  }

  public T getData() {
    return data;
  }

  public void setData(T data) {
    this.data = data;
  }
}

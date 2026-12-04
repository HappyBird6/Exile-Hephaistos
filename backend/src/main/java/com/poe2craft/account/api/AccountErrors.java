package com.poe2craft.account.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice(assignableTypes = AccountController.class)
class AccountErrors {
  /** 보관함 문서 한도에만 재시도 판정용 코드를 제공한다. 다른 거절은 기존 오류 처리기로 전달한다. */
  @ExceptionHandler(ResponseStatusException.class)
  public ProblemDetail documentLimit(ResponseStatusException error) {
    if (error.getStatusCode() != HttpStatus.PAYLOAD_TOO_LARGE
        || !"LIBRARY_DOCUMENT_TOO_LARGE".equals(error.getReason())) throw error;
    var problem = ProblemDetail.forStatus(error.getStatusCode());
    problem.setProperty("code", error.getReason());
    return problem;
  }
}

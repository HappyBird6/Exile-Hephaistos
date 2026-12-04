package com.poe2craft.community.api;

import com.poe2craft.community.api.dto.Deletion;
import com.poe2craft.community.api.dto.TextEdit;
import com.poe2craft.community.application.SessionBoard;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;

/**
 * 공유 제작 세션의 게시판 API다. identity는 작성자를 식별하고 board는 게시물을 관리한다. context와 options는 세션 정보와 검색 조건,
 * list·get·mine은 목록·상세·내 게시물을 반환한다. create·update·editText·delete는 작성·수정·본문 편집·삭제를 처리한다.
 */
@ConditionalOnProperty(name = "backend.public-features.community", havingValue = "true")
@RestController
@RequestMapping("/api/community")
public class CommunityController {
  private final SessionBoard board;
  private final CommunityIdentity identity;

  public CommunityController(SessionBoard board, CommunityIdentity identity) {
    this.board = board;
    this.identity = identity;
  }

  @GetMapping("/context")
  public Map<String, Object> context(HttpServletRequest r, HttpServletResponse s) {
    identity.actor(r, s, false);
    s.setHeader("Cache-Control", "no-store");
    var session = r.getSession();
    String token = (String) session.getAttribute("account.csrf");
    if (token == null) {
      token = UUID.randomUUID().toString();
      session.setAttribute("account.csrf", token);
    }
    return Map.of("csrf", token);
  }

  @GetMapping("/options")
  public Map<String, Object> options() {
    return board.options();
  }

  @GetMapping("/posts")
  public SessionBoard.Page list(
      @RequestParam(required = false) String base,
      @RequestParam(required = false) String version,
      @RequestParam(required = false) UUID author,
      @RequestParam(defaultValue = "1") int page,
      @RequestParam(defaultValue = "newest") String sort,
      @RequestParam(required = false) String itemClass) {
    return board.list(base, version, author, page, sort, itemClass);
  }

  @GetMapping("/posts/{id}")
  public SessionBoard.Post get(@PathVariable UUID id) {
    return board.get(id);
  }

  @GetMapping("/mine")
  public List<SessionBoard.Summary> mine(
      @RequestParam String source, HttpServletRequest r, HttpServletResponse s) {
    s.setHeader("Cache-Control", "no-store");
    return board.mine(identity.actor(r, s, true), source);
  }

  @PostMapping("/posts")
  public SessionBoard.Post create(
      @RequestBody SessionBoard.Draft d, HttpServletRequest r, HttpServletResponse s) {
    return board.create(identity.actor(r, s, true), d);
  }

  @PutMapping("/posts/{id}")
  public SessionBoard.Post update(
      @PathVariable UUID id,
      @RequestBody SessionBoard.Draft d,
      HttpServletRequest r,
      HttpServletResponse s) {
    return board.update(identity.actor(r, s, true), id, d);
  }

  @PutMapping("/posts/{id}/text")
  public SessionBoard.Post editText(
      @PathVariable UUID id,
      @RequestBody TextEdit edit,
      HttpServletRequest r,
      HttpServletResponse s) {
    return board.editText(
        identity.actor(r, s, true), id, edit.title(), edit.body(), edit.revision());
  }

  @PostMapping("/posts/{id}/delete")
  public void delete(
      @PathVariable UUID id, @RequestBody Deletion d, HttpServletRequest r, HttpServletResponse s) {
    board.delete(identity.actor(r, s, true), id, d.password(), d.revision());
  }
}

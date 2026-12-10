/**
 * 객실 도메인의 controller 패키지.
 *
 * <p>HTTP 요청을 받고 응답을 돌려주는 곳입니다. 비즈니스 로직은 service 로 넘깁니다.
 *
 * <p>들어 있는 파일
 * <ul>
 *   <li>{@code RoomController} — 객실 API 5개 (목록·상세·등록·수정·상태 변경)</li>
 *   <li>{@code RoomStatusLogController} — 객실 상태 변경 이력 API 2개 (목록·상세)</li>
 *   <li>{@code HousekeepingTaskController} — 청소/점검 작업 스케줄 API 6개 (목록·청소 담당 목록·상세·등록·수정·상태 변경)</li>
 * </ul>
 */
package com.stayhub.room.controller;

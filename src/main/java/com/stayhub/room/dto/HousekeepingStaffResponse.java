package com.stayhub.room.dto;

import com.stayhub.account.entity.User;

/**
 * 청소 담당 목록 응답 (GET /api/housekeeping-tasks/staff). ROM-003
 *
 * <p>청소 스케줄 화면에서 담당 스태프를 이름으로 고를 때 씁니다. 배정에 필요한 ID와 이름만 담고, 연락처·이메일은 담지 않습니다.
 */
public record HousekeepingStaffResponse(
		Long id,
		String name
) {

	public static HousekeepingStaffResponse from(User user) {
		return new HousekeepingStaffResponse(user.getId(), user.getName());
	}
}

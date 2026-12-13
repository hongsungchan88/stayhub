package com.stayhub.room.service;

import com.stayhub.account.entity.User;
import com.stayhub.account.entity.UserRole;
import com.stayhub.account.repository.UserRepository;
import com.stayhub.common.BusinessException;
import com.stayhub.common.EntityStatus;
import com.stayhub.common.PageResponse;
import com.stayhub.room.dto.HousekeepingStaffResponse;
import com.stayhub.room.dto.HousekeepingTaskCreateRequest;
import com.stayhub.room.dto.HousekeepingTaskResponse;
import com.stayhub.room.dto.HousekeepingTaskStatusChangeRequest;
import com.stayhub.room.dto.HousekeepingTaskUpdateRequest;
import com.stayhub.room.dto.RoomStatusChangeRequest;
import com.stayhub.room.entity.HousekeepingTask;
import com.stayhub.room.entity.HousekeepingTaskStatus;
import com.stayhub.room.entity.HousekeepingTaskType;
import com.stayhub.room.entity.RoomStatus;
import com.stayhub.room.repository.HousekeepingTaskRepository;
import com.stayhub.room.repository.RoomRepository;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 청소/점검 작업 스케줄 업무 로직.
 *
 * <p>컨트롤러에게 요청 DTO를 받아 엔티티를 만들거나 고치고, 결과를 응답 DTO로 바꿔 돌려줍니다.
 * 엔티티는 이 클래스 밖으로 나가지 않습니다.
 *
 * <p><b>트랜잭션 규칙</b> — 클래스에 {@code @Transactional(readOnly = true)}, 쓰기 메서드(등록·수정·상태 변경)에만 {@code @Transactional}.
 *
 * <p><b>관리자 알림</b> — ROM-003 예외 처리의 "스태프 부족·일정 중복 시 관리자 알림 및 수동 재배정"은
 * 1차에서 서버 로그로 남깁니다. 로그 줄은 모두 {@code [관리자 알림]}으로 시작합니다.
 * 담당 스태프 없이 청소 작업이 생길 때, 같은 스태프에게 같은 배정 일시의 작업이 겹칠 때, 재배정할 때 남깁니다.
 * 자동 배정과 화면 알림은 v2에서 합니다.
 */
@Service
@Transactional(readOnly = true)
public class HousekeepingTaskService {

	private static final Logger log = LoggerFactory.getLogger(HousekeepingTaskService.class);

	/** 목록 정렬: task_id 오름차순(등록 순). */
	private static final Sort LIST_SORT = Sort.by(
			Sort.Order.asc("id")
	);

	private final HousekeepingTaskRepository housekeepingTaskRepository;
	private final RoomRepository roomRepository;
	private final RoomService roomService;
	private final UserRepository userRepository;

	public HousekeepingTaskService(
			HousekeepingTaskRepository housekeepingTaskRepository,
			RoomRepository roomRepository,
			RoomService roomService,
			UserRepository userRepository
	) {
		this.housekeepingTaskRepository = housekeepingTaskRepository;
		this.roomRepository = roomRepository;
		this.roomService = roomService;
		this.userRepository = userRepository;
	}

	/**
	 * 목록. 한 페이지 20건.
	 *
	 * @param page 0부터 시작
	 */
	public PageResponse<HousekeepingTaskResponse> getList(int page) {
		Pageable pageable = PageRequest.of(page, PageResponse.DEFAULT_PAGE_SIZE, LIST_SORT);
		return PageResponse.from(housekeepingTaskRepository.findAll(pageable).map(HousekeepingTaskResponse::from));
	}

	/**
	 * 청소 담당 목록(ROM-003, 총괄 결정 2026-12-10). 담당 스태프로 배정할 수 있는 계정만, 이름순으로 돌려줍니다.
	 * 배정 확인({@link #checkAssignableStaff})과 같은 기준: 삭제되지 않은(ACTIVE) 청소 담당(CLEANING) 계정입니다.
	 * 계정 쪽 조회 메서드를 그대로 쓰고 역할은 여기서 거릅니다(직원 수가 적어 페이지를 나누지 않음).
	 */
	public List<HousekeepingStaffResponse> getAssignableStaff() {
		return userRepository.findByStatus(EntityStatus.ACTIVE, Pageable.unpaged()).stream()
				.filter(user -> user.getRole() == UserRole.CLEANING)
				.sorted(Comparator.comparing(User::getName).thenComparing(User::getId))
				.map(HousekeepingStaffResponse::from)
				.toList();
	}

	/** 상세. 없는 항목이면 BusinessException. */
	public HousekeepingTaskResponse getDetail(Long id) {
		return HousekeepingTaskResponse.from(findOrThrow(id));
	}

	/** 등록. 없는 객실이거나 배정할 수 없는 스태프면 BusinessException. */
	@Transactional
	public HousekeepingTaskResponse create(HousekeepingTaskCreateRequest request) {
		checkRoomExists(request.roomId());
		checkAssignableStaff(request.assignedStaffId());
		HousekeepingTask housekeepingTask = HousekeepingTask.create(
				request.roomId(),
				request.taskType(),
				request.checkoutTime(),
				request.assignedStaffId(),
				request.isReassigned(),
				request.scheduledAt()
		);
		HousekeepingTask saved = housekeepingTaskRepository.save(housekeepingTask);
		warnIfDoubleBooked(saved);
		return HousekeepingTaskResponse.from(saved);
	}

	/**
	 * 수정. 없는 항목이거나 없는 객실이거나 배정할 수 없는 스태프면 BusinessException.
	 * 배정됨(SCHEDULED) 상태의 작업만 고칠 수 있습니다. 진행 중·완료 작업은 반려합니다(총괄 결정 2026-12-11).
	 */
	@Transactional
	public HousekeepingTaskResponse update(Long id, HousekeepingTaskUpdateRequest request) {
		HousekeepingTask housekeepingTask = findOrThrow(id);
		if (housekeepingTask.getStatus() != HousekeepingTaskStatus.SCHEDULED) {
			throw new BusinessException("배정됨 상태의 작업만 수정할 수 있습니다.");
		}
		checkRoomExists(request.roomId());
		checkAssignableStaff(request.assignedStaffId());
		Long previousStaffId = housekeepingTask.getAssignedStaffId();
		housekeepingTask.update(
				request.roomId(),
				request.taskType(),
				request.checkoutTime(),
				request.assignedStaffId(),
				request.isReassigned(),
				request.scheduledAt()
		);
		// save()를 부르지 않아도 트랜잭션이 끝날 때 바뀐 값이 자동으로 DB에 반영됩니다. (변경 감지)
		// 다만 수정일시(updatedAt)는 반영되는 순간에 채워지므로, 응답에 새 값을 담으려고 먼저 반영합니다.
		housekeepingTaskRepository.flush();
		if (housekeepingTask.isReassigned() && !Objects.equals(previousStaffId, housekeepingTask.getAssignedStaffId())) {
			log.info("[관리자 알림] 청소 작업 재배정: 작업 ID {}, 객실 {}, 스태프 ID {} → {}",
					housekeepingTask.getId(), roomNumber(housekeepingTask.getRoomId()),
					previousStaffId == null ? "없음" : previousStaffId, housekeepingTask.getAssignedStaffId());
		}
		warnIfDoubleBooked(housekeepingTask);
		return HousekeepingTaskResponse.from(housekeepingTask);
	}

	/**
	 * 작업 상태 변경(ROM-003). 순서는 SCHEDULED → IN_PROGRESS → COMPLETED만 허용합니다.
	 *
	 * <p>청소 작업이면 객실 상태도 {@link RoomService#changeStatus}로 함께 바꿉니다.
	 * 청소 시작은 CLEANING_NEEDED → CLEANING, 청소 완료는 CLEANING → VACANT입니다. 점검 작업은 객실 상태를 바꾸지 않습니다.
	 *
	 * <p>작업과 객실은 한 트랜잭션이라 둘 다 바뀌거나 둘 다 안 바뀝니다. 객실 상태가 기대한 값과 달라 반려되면
	 * 이 메서드가 전체를 되돌리므로, RoomService가 남기려던 충돌 이력도 남지 않습니다.
	 *
	 * @param changedBy 변경 담당자 ID. 컨트롤러가 로그인 세션에서 꺼내 넘깁니다.
	 */
	@Transactional
	public HousekeepingTaskResponse changeStatus(Long id, HousekeepingTaskStatusChangeRequest request, Long changedBy) {
		HousekeepingTask housekeepingTask = findOrThrow(id);
		HousekeepingTaskStatus newStatus = request.newStatus();
		validateTransition(housekeepingTask.getStatus(), newStatus);

		if (housekeepingTask.getTaskType() == HousekeepingTaskType.CLEANING) {
			changeRoomStatus(housekeepingTask.getRoomId(), newStatus, changedBy);
		}
		housekeepingTask.changeStatus(newStatus);
		// 수정일시(updatedAt)를 응답에 담으려고 먼저 반영합니다. (update와 같은 이유)
		housekeepingTaskRepository.flush();
		return HousekeepingTaskResponse.from(housekeepingTask);
	}

	/**
	 * 체크아웃 후 처리(ROM-003, RSV-004). 객실을 투숙 중(OCCUPIED) → 청소 필요(CLEANING_NEEDED)로 바꾸고,
	 * 그 객실의 청소 작업을 배정됨(SCHEDULED) 상태로 하나 만듭니다.
	 *
	 * <p>그 객실에 아직 시작하지 않은 청소 작업(CLEANING, SCHEDULED)이 이미 있으면 새로 만들지 않고,
	 * 그 작업(배정 일시가 가장 이른 것)에 실제 체크아웃 시각만 적어 돌려줍니다. 미리 정한 담당 스태프와 배정 일시는 그대로 둡니다.
	 * 청소 스케줄 화면에서 체크아웃 예정 객실의 청소를 미리 배정해 둔 경우, 같은 객실에 청소 작업이 두 개 생기지 않게 하려는 것입니다.
	 *
	 * <p>{@code ReservationService.changeStatus}의 CHECKED_OUT 처리에서, 미정산 확인
	 * ({@code AdditionalChargeService.checkAllSettled})을 통과한 뒤 부릅니다.
	 * 객실 상태 변경과 작업 등록은 부른 쪽 트랜잭션에 함께 묶이므로 셋 중 하나라도 실패하면 모두 되돌려집니다.
	 *
	 * <p>새로 만들 때는 작업의 체크아웃 시각과 배정 일시를 둘 다 {@code checkoutTime}으로 넣습니다.
	 * 담당 스태프는 비워 둡니다(assigned_staff_id NULL). 스태프 근무 현황을 읽을 방법이 아직 없어서,
	 * 청소 스케줄 화면에서 [재배정]으로 정합니다(1차는 수동 배정). 담당 스태프가 없는 작업이 되면
	 * {@code [관리자 알림]} 서버 로그를 남깁니다. 스태프 자동 배정은 v2입니다.
	 *
	 * @param roomId       체크아웃한 예약의 객실 ID
	 * @param checkoutTime 체크아웃 완료 시각
	 * @param changedBy    처리한 담당자 ID. 객실 상태 변경 이력(room_status_logs)에 남습니다.
	 */
	@Transactional
	public HousekeepingTaskResponse createCheckoutCleaning(Long roomId, LocalDateTime checkoutTime, Long changedBy) {
		checkRoomExists(roomId);
		checkRoomStatus(roomId, RoomStatus.OCCUPIED, "객실이 투숙 중 상태가 아니라 체크아웃 청소를 배정할 수 없습니다.");
		roomService.changeStatus(roomId, new RoomStatusChangeRequest(
				RoomStatus.OCCUPIED, RoomStatus.CLEANING_NEEDED, "체크아웃"), changedBy);

		// 청소 스케줄 화면에서 미리 만들어 둔 청소 작업이 있으면 새로 만들지 않고 그 작업을 씁니다.
		HousekeepingTask scheduledCleaning = housekeepingTaskRepository
				.findFirstByRoomIdAndTaskTypeAndStatusOrderByScheduledAtAscIdAsc(
						roomId, HousekeepingTaskType.CLEANING, HousekeepingTaskStatus.SCHEDULED)
				.orElse(null);
		if (scheduledCleaning != null) {
			scheduledCleaning.recordCheckout(checkoutTime);
			// 수정일시(updatedAt)를 응답에 담으려고 먼저 반영합니다. (update와 같은 이유)
			housekeepingTaskRepository.flush();
			warnIfUnassigned(scheduledCleaning);
			return HousekeepingTaskResponse.from(scheduledCleaning);
		}

		HousekeepingTask housekeepingTask = HousekeepingTask.create(
				roomId,
				HousekeepingTaskType.CLEANING,
				checkoutTime,
				null,
				false,
				checkoutTime
		);
		HousekeepingTask saved = housekeepingTaskRepository.save(housekeepingTask);
		warnIfUnassigned(saved);
		return HousekeepingTaskResponse.from(saved);
	}

	/** 담당 스태프가 없는 작업이면 수동 배정이 필요하다는 관리자 알림 로그를 남깁니다(스태프 부족). */
	private void warnIfUnassigned(HousekeepingTask task) {
		if (task.getAssignedStaffId() == null) {
			log.warn("[관리자 알림] 청소 담당 스태프 미배정: 작업 ID {}, 객실 {}. 청소 스케줄 화면에서 배정해 주세요.",
					task.getId(), roomNumber(task.getRoomId()));
		}
	}

	/**
	 * 같은 스태프에게 같은 배정 일시의 끝나지 않은 작업이 또 있으면 관리자 알림 로그를 남깁니다(일정 중복).
	 * 등록·수정은 막지 않습니다. 재배정은 담당자가 청소 스케줄 화면에서 합니다.
	 */
	private void warnIfDoubleBooked(HousekeepingTask task) {
		if (task.getAssignedStaffId() == null || task.getStatus() == HousekeepingTaskStatus.COMPLETED) {
			return;
		}
		List<Long> overlapping = housekeepingTaskRepository
				.findByAssignedStaffIdAndScheduledAtAndStatusNot(
						task.getAssignedStaffId(), task.getScheduledAt(), HousekeepingTaskStatus.COMPLETED)
				.stream()
				.map(HousekeepingTask::getId)
				.filter(otherId -> !otherId.equals(task.getId()))
				.toList();
		if (!overlapping.isEmpty()) {
			log.warn("[관리자 알림] 청소 일정 중복: 스태프 ID {}, 배정 일시 {}, 작업 ID {}, 겹치는 작업 ID {}. 청소 스케줄 화면에서 재배정해 주세요.",
					task.getAssignedStaffId(), task.getScheduledAt(), task.getId(), overlapping);
		}
	}

	/** 로그에 쓸 객실 번호. */
	private String roomNumber(Long roomId) {
		return roomService.getDetail(roomId).roomNumber();
	}

	/**
	 * 작업 대상 객실이 있는지 확인합니다(정책 42행 — DB FK 대신 서비스에서 참조 대상 확인).
	 * 없으면 상태 변경 때 객실을 못 찾아 실패하므로, 등록·수정 단계에서 먼저 막습니다.
	 */
	private void checkRoomExists(Long roomId) {
		if (!roomRepository.existsById(roomId)) {
			throw new BusinessException("객실을 찾을 수 없습니다.");
		}
	}

	/**
	 * 담당 스태프는 삭제되지 않은 청소 담당(CLEANING) 계정이어야 합니다. 비워 두면(미배정) 확인하지 않습니다.
	 * 정책정의서 "테이블 참조(FK) 표현"에 따라 참조 대상이 있는지 서비스에서 확인합니다.
	 */
	private void checkAssignableStaff(Long staffId) {
		if (staffId == null) {
			return;
		}
		User staff = userRepository.findByIdAndStatus(staffId, EntityStatus.ACTIVE)
				.orElseThrow(() -> new BusinessException("담당 스태프를 찾을 수 없습니다."));
		if (staff.getRole() != UserRole.CLEANING) {
			throw new BusinessException("청소 담당 계정에만 작업을 배정할 수 있습니다.");
		}
	}

	/** 한 단계 앞으로 가는 변경만 통과시킵니다. */
	private void validateTransition(HousekeepingTaskStatus current, HousekeepingTaskStatus next) {
		boolean allowed = (current == HousekeepingTaskStatus.SCHEDULED && next == HousekeepingTaskStatus.IN_PROGRESS)
				|| (current == HousekeepingTaskStatus.IN_PROGRESS && next == HousekeepingTaskStatus.COMPLETED);
		if (!allowed) {
			throw new BusinessException("작업 상태는 배정됨 → 진행 중 → 완료 순서로만 바꿀 수 있습니다.");
		}
	}

	/** 작업 상태에 맞춰 객실 상태를 바꿉니다. */
	private void changeRoomStatus(Long roomId, HousekeepingTaskStatus newStatus, Long changedBy) {
		if (newStatus == HousekeepingTaskStatus.IN_PROGRESS) {
			checkRoomStatus(roomId, RoomStatus.CLEANING_NEEDED, "객실이 청소 필요 상태가 아니라 청소를 시작할 수 없습니다.");
			roomService.changeStatus(roomId, new RoomStatusChangeRequest(
					RoomStatus.CLEANING_NEEDED, RoomStatus.CLEANING, "청소 시작"), changedBy);
		} else {
			checkRoomStatus(roomId, RoomStatus.CLEANING, "객실이 청소 중 상태가 아니라 청소를 완료할 수 없습니다.");
			roomService.changeStatus(roomId, new RoomStatusChangeRequest(
					RoomStatus.CLEANING, RoomStatus.VACANT, "청소 완료"), changedBy);
		}
	}

	/** 객실 상태가 맞지 않으면 실제 이유를 알려 줍니다. 확인 없이 부르면 "다른 담당자가 먼저…" 문구가 나갑니다. */
	private void checkRoomStatus(Long roomId, RoomStatus required, String message) {
		if (roomService.getDetail(roomId).status() != required) {
			throw new BusinessException(message);
		}
	}

	/** 항목 하나를 찾습니다. 없으면 예외. */
	private HousekeepingTask findOrThrow(Long id) {
		return housekeepingTaskRepository.findById(id)
				.orElseThrow(() -> new BusinessException("청소/점검 작업을 찾을 수 없습니다."));
	}
}

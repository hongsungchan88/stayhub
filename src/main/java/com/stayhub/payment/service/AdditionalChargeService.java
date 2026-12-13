package com.stayhub.payment.service;

import com.stayhub.common.BusinessException;
import com.stayhub.common.PageResponse;
import com.stayhub.payment.dto.AdditionalChargeCreateRequest;
import com.stayhub.payment.dto.AdditionalChargeResponse;
import com.stayhub.payment.dto.AdditionalChargeUpdateRequest;
import com.stayhub.payment.entity.AdditionalCharge;
import com.stayhub.payment.entity.Payment;
import com.stayhub.payment.entity.PaymentStatus;
import com.stayhub.payment.repository.AdditionalChargeRepository;
import com.stayhub.payment.repository.PaymentRepository;
import com.stayhub.reservation.entity.Reservation;
import com.stayhub.reservation.entity.ReservationStatus;
import com.stayhub.reservation.repository.ReservationRepository;
import java.util.EnumSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추가 요금 업무 로직.
 *
 * <p>컨트롤러에게 요청 DTO를 받아 엔티티를 만들거나 고치고, 결과를 응답 DTO로 바꿔 돌려줍니다.
 * 엔티티는 이 클래스 밖으로 나가지 않습니다.
 *
 * <p><b>트랜잭션 규칙</b> — 클래스에 {@code @Transactional(readOnly = true)}, 쓰기 메서드(등록·수정)에만 {@code @Transactional}.
 */
@Service
@Transactional(readOnly = true)
public class AdditionalChargeService {

	private static final Logger log = LoggerFactory.getLogger(AdditionalChargeService.class);

	/** 목록 정렬: charge_id 오름차순(등록 순). */
	private static final Sort LIST_SORT = Sort.by(
			Sort.Order.asc("id")
	);

	/** 추가 요금을 새로 걸 수 없는 예약 상태. 취소·노쇼 예약에는 받을 손님이 없습니다. */
	private static final Set<ReservationStatus> CLOSED_STATUSES = EnumSet.of(ReservationStatus.CANCELLED, ReservationStatus.NOSHOW);

	private final AdditionalChargeRepository additionalChargeRepository;
	private final PaymentRepository paymentRepository;
	private final ReservationRepository reservationRepository;

	public AdditionalChargeService(
			AdditionalChargeRepository additionalChargeRepository,
			PaymentRepository paymentRepository,
			ReservationRepository reservationRepository
	) {
		this.additionalChargeRepository = additionalChargeRepository;
		this.paymentRepository = paymentRepository;
		this.reservationRepository = reservationRepository;
	}

	/**
	 * 목록. 한 페이지 20건.
	 *
	 * @param page 0부터 시작
	 */
	public PageResponse<AdditionalChargeResponse> getList(int page) {
		Pageable pageable = PageRequest.of(page, PageResponse.DEFAULT_PAGE_SIZE, LIST_SORT);
		Page<AdditionalCharge> charges = additionalChargeRepository.findAll(pageable);
		// 이 페이지의 예약을 한 번에 찾습니다(줄마다 찾으면 최대 20번 조회)
		Set<Long> reservationIds = charges.stream().map(AdditionalCharge::getReservationId).collect(Collectors.toSet());
		Map<Long, Reservation> reservations = reservationRepository.findAllById(reservationIds).stream()
				.collect(Collectors.toMap(Reservation::getId, Function.identity()));
		return PageResponse.from(charges.map(c -> AdditionalChargeResponse.from(c, reservations.get(c.getReservationId()))));
	}

	/** 상세. 없는 항목이면 BusinessException. */
	public AdditionalChargeResponse getDetail(Long id) {
		return toResponse(findOrThrow(id));
	}

	/** 등록. 합산 정보가 맞지 않으면 BusinessException. */
	@Transactional
	public AdditionalChargeResponse create(AdditionalChargeCreateRequest request) {
		validateReservationOpen(request.reservationId());
		validateMerge(request.reservationId(), request.isMerged(), request.paymentId());

		AdditionalCharge additionalCharge = AdditionalCharge.create(
				request.reservationId(),
				request.chargeType(),
				request.description(),
				request.amount(),
				request.isMerged(),
				request.paymentId(),
				request.isSettled()
		);
		return toResponse(additionalChargeRepository.save(additionalCharge));
	}

	/**
	 * 수정. 없는 항목이거나 합산 정보가 맞지 않으면 BusinessException.
	 * 정산된(is_settled = TRUE) 추가 요금은 정산 취소만 받습니다. 정산 여부만 FALSE로 바꾸고 나머지 값은 그대로인 요청이고,
	 * 그 밖의 수정은 반려합니다. 고치려면 정산을 취소한 뒤 다시 수정합니다(총괄 결정 2026-12-11).
	 */
	@Transactional
	public AdditionalChargeResponse update(Long id, AdditionalChargeUpdateRequest request) {
		AdditionalCharge additionalCharge = findOrThrow(id);
		if (additionalCharge.isSettled() && !isSettlementCancel(additionalCharge, request)) {
			throw new BusinessException("정산된 추가 요금은 수정할 수 없습니다. 정산을 취소한 뒤 수정해 주세요.");
		}
		// 예약을 바꿀 때만 확인합니다. 이미 걸린 요금은 예약이 취소된 뒤에도 정산 처리할 수 있어야 합니다
		if (!Objects.equals(additionalCharge.getReservationId(), request.reservationId())) {
			validateReservationOpen(request.reservationId());
		}
		// 합산 정보(예약·합산 여부·결제)를 바꿀 때만 확인합니다. 이미 합산된 요금은 그 결제가 환불 요청·환불된 뒤에도 정산 처리할 수 있어야 합니다
		if (isMergeChanged(additionalCharge, request)) {
			validateMerge(request.reservationId(), request.isMerged(), request.paymentId());
		}

		additionalCharge.update(
				request.reservationId(),
				request.chargeType(),
				request.description(),
				request.amount(),
				request.isMerged(),
				request.paymentId(),
				request.isSettled()
		);
		// save()를 부르지 않아도 트랜잭션이 끝날 때 바뀐 값이 자동으로 DB에 반영됩니다. (변경 감지)
		// 다만 수정일시(updatedAt)는 반영되는 순간에 채워지므로, 응답에 새 값을 담으려고 먼저 반영합니다.
		additionalChargeRepository.flush();
		return toResponse(additionalCharge);
	}

	/**
	 * 이 예약에 미정산(is_settled = FALSE) 추가 요금이 있는지 알려 줍니다(PAY-002, RSV-004).
	 * 체크아웃 화면에서 [체크아웃] 버튼을 비활성으로 둘지 정할 때 씁니다(SCR-RSV-05).
	 */
	public boolean hasUnsettledCharges(Long reservationId) {
		return additionalChargeRepository.existsByReservationIdAndIsSettledFalse(reservationId);
	}

	/**
	 * 체크아웃 전 확인(PAY-002 "미납 시 체크아웃 보류", RSV-004 "미정산 금액 존재 시 체크아웃 차단").
	 * 미정산 추가 요금이 있으면 BusinessException을 던집니다.
	 *
	 * <p>{@code ReservationService.changeStatus}의 CHECKED_OUT 처리에서 상태를 바꾸기 전에 부릅니다.
	 * 같은 트랜잭션에서 예외가 나므로 예약 상태 변경도 함께 되돌려집니다.
	 */
	public void checkAllSettled(Long reservationId) {
		if (hasUnsettledCharges(reservationId)) {
			// PAY-002 예외 처리 "미납 시 체크아웃 보류 처리 및 알림 발송". 1차는 서버 로그로 알립니다.
			log.warn("[관리자 알림] 미정산 추가 요금으로 체크아웃 보류: 예약 ID {}. 추가 요금 등록 화면에서 정산해 주세요.", reservationId);
			throw new BusinessException("정산되지 않은 추가 요금이 있어 체크아웃할 수 없습니다. 추가 요금을 먼저 정산해 주세요.");
		}
	}

	/**
	 * 없는 예약이거나 취소·노쇼 예약이면 BusinessException.
	 * 정책정의서 "테이블 참조(FK) 표현"에 따라 참조 대상이 있는지 서비스에서 확인합니다.
	 */
	private void validateReservationOpen(Long reservationId) {
		Reservation reservation = reservationRepository.findById(reservationId)
				.orElseThrow(() -> new BusinessException("예약을 찾을 수 없습니다."));
		if (CLOSED_STATUSES.contains(reservation.getStatus())) {
			throw new BusinessException("취소되거나 노쇼 처리된 예약에는 추가 요금을 등록할 수 없습니다.");
		}
	}

	/** 응답으로 바꿉니다. 예약 번호·손님 이름을 채우려고 예약을 찾습니다. */
	private AdditionalChargeResponse toResponse(AdditionalCharge additionalCharge) {
		return AdditionalChargeResponse.from(additionalCharge,
				reservationRepository.findById(additionalCharge.getReservationId()).orElse(null));
	}

	/**
	 * 합산 정보를 확인합니다(PAY-002). 합산하면 같은 예약의 결제를 지정해야 하고, 합산하지 않으면 결제를 지정할 수 없습니다.
	 * 이 확인이 없으면 다른 예약의 결제 합계에 금액이 더해질 수 있습니다.
	 * 합산은 결제 완료(COMPLETED) 결제에만 합니다. 실패·환불 중·환불된 결제에 더하면 받을 수 없는 금액이 합계에 잡힙니다.
	 */
	private void validateMerge(Long reservationId, Boolean isMerged, Long paymentId) {
		if (!Boolean.TRUE.equals(isMerged)) {
			if (paymentId != null) {
				throw new BusinessException("합산하지 않는 추가 요금에는 결제를 지정할 수 없습니다.");
			}
			return;
		}
		if (paymentId == null) {
			throw new BusinessException("합산할 결제를 선택해 주세요.");
		}
		Payment payment = paymentRepository.findById(paymentId)
				.orElseThrow(() -> new BusinessException("합산할 결제 내역을 찾을 수 없습니다."));
		if (!payment.getReservationId().equals(reservationId)) {
			throw new BusinessException("같은 예약의 결제에만 합산할 수 있습니다.");
		}
		if (payment.getPaymentStatus() != PaymentStatus.COMPLETED) {
			throw new BusinessException("결제 완료 상태의 결제에만 합산할 수 있습니다.");
		}
	}

	/** 수정 요청이 정산 취소인지. 정산 여부만 FALSE로 바꾸고 나머지 값은 지금과 같아야 합니다. */
	private static boolean isSettlementCancel(AdditionalCharge additionalCharge, AdditionalChargeUpdateRequest request) {
		return !Boolean.TRUE.equals(request.isSettled())
				&& Objects.equals(additionalCharge.getReservationId(), request.reservationId())
				&& additionalCharge.getChargeType() == request.chargeType()
				&& Objects.equals(additionalCharge.getDescription(), request.description())
				&& request.amount() != null && additionalCharge.getAmount().compareTo(request.amount()) == 0
				&& additionalCharge.isMerged() == Boolean.TRUE.equals(request.isMerged())
				&& Objects.equals(additionalCharge.getPaymentId(), request.paymentId());
	}

	/** 수정 요청이 예약·합산 여부·합산할 결제 중 하나라도 바꾸는지. */
	private static boolean isMergeChanged(AdditionalCharge additionalCharge, AdditionalChargeUpdateRequest request) {
		return !Objects.equals(additionalCharge.getReservationId(), request.reservationId())
				|| additionalCharge.isMerged() != Boolean.TRUE.equals(request.isMerged())
				|| !Objects.equals(additionalCharge.getPaymentId(), request.paymentId());
	}

	/** 항목 하나를 찾습니다. 없으면 예외. */
	private AdditionalCharge findOrThrow(Long id) {
		return additionalChargeRepository.findById(id)
				.orElseThrow(() -> new BusinessException("추가 요금을 찾을 수 없습니다."));
	}
}

package com.stayhub.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.stayhub.channel.repository.ChannelRepository;
import com.stayhub.common.BusinessException;
import com.stayhub.common.PageResponse;
import com.stayhub.common.PropertyScope;
import com.stayhub.payment.dto.AdditionalChargeCreateRequest;
import com.stayhub.payment.dto.AdditionalChargeResponse;
import com.stayhub.payment.dto.AdditionalChargeUpdateRequest;
import com.stayhub.payment.dto.PaymentCreateRequest;
import com.stayhub.payment.entity.AdditionalChargeType;
import com.stayhub.payment.entity.PaymentStatus;
import com.stayhub.payment.repository.AdditionalChargeRepository;
import com.stayhub.payment.repository.PaymentRepository;
import com.stayhub.payment.service.AdditionalChargeService;
import com.stayhub.payment.service.PaymentService;
import com.stayhub.reservation.entity.Reservation;
import com.stayhub.reservation.entity.ReservationStatus;
import com.stayhub.reservation.repository.ReservationRepository;
import com.stayhub.room.entity.Room;
import com.stayhub.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * 추가 요금 서비스 테스트.
 *
 * <p>실제 DB(application-local.yml의 MySQL)에 붙어서 등록·조회·수정이 제대로 되는지 확인합니다.
 * {@code @Transactional}이 붙어 있어서 테스트가 끝나면 넣었던 데이터가 전부 되돌려집니다(롤백).
 * 삭제 기능이 없는 테이블이라 삭제 테스트는 없습니다.
 */
@SpringBootTest
@Transactional
@ExtendWith(OutputCaptureExtension.class)
class AdditionalChargeServiceTest {

	@Autowired
	private AdditionalChargeService additionalChargeService;

	@Autowired
	private AdditionalChargeRepository additionalChargeRepository;

	@Autowired
	private PaymentService paymentService;

	@Autowired
	private PaymentRepository paymentRepository;

	@Autowired
	private ChannelRepository channelRepository;

	@Autowired
	private ReservationRepository reservationRepository;

	@Autowired
	private RoomRepository roomRepository;

	/** 추가 요금을 걸 예약 두 개. */
	private Long reservationId;
	private Long otherReservationId;

	@BeforeEach
	void setUp() {
		// 개발 DB에 이미 들어 있는 데이터 때문에 결과가 흔들리지 않도록 테스트 안에서만 비웁니다.
		// @Transactional이라 테스트가 끝나면 지운 것까지 원래대로 돌아옵니다.
		// 경고: @Transactional을 지우면 개발 DB의 이 테이블이 실제로 비워집니다. 지우지 마세요.
		additionalChargeRepository.deleteAll();
		reservationId = saveReservation("RCHG-A", null).getId();
		otherReservationId = saveReservation("RCHG-B", null).getId();
	}

	@Test
	@DisplayName("등록하면 목록에 나온다")
	void createThenAppearsInList() {
		AdditionalChargeResponse created = additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));

		PageResponse<AdditionalChargeResponse> all = additionalChargeService.getList(0);
		assertThat(all.content()).extracting(AdditionalChargeResponse::id).containsExactly(created.id());

		// 비워 보낸 합산·정산 여부는 false, 청구 일시는 지금 시각으로 채워진다
		assertThat(created.isMerged()).isFalse();
		assertThat(created.isSettled()).isFalse();
		assertThat(created.chargedAt()).isNotNull();
	}

	@Test
	@DisplayName("수정하면 바뀐 값이 조회된다")
	void updateIsApplied() {
		AdditionalChargeResponse created = additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));
		Long paymentId = createPayment(otherReservationId);

		additionalChargeService.update(created.id(), new AdditionalChargeUpdateRequest(
				otherReservationId, AdditionalChargeType.LATE_CHECKOUT, "2시간 연장", new BigDecimal("30000.00"), true, paymentId, true));

		AdditionalChargeResponse found = additionalChargeService.getDetail(created.id());
		assertThat(found.reservationId()).isEqualTo(otherReservationId);
		assertThat(found.chargeType()).isEqualTo(AdditionalChargeType.LATE_CHECKOUT);
		assertThat(found.description()).isEqualTo("2시간 연장");
		assertThat(found.amount()).isEqualByComparingTo("30000.00");
		assertThat(found.isMerged()).isTrue();
		assertThat(found.paymentId()).isEqualTo(paymentId);
		assertThat(found.isSettled()).isTrue();
	}

	@Test
	@DisplayName("없는 항목을 상세 조회하면 BusinessException이 난다")
	void getMissingThrows() {
		assertThatThrownBy(() -> additionalChargeService.getDetail(99999L))
				.isInstanceOf(BusinessException.class)
				.hasMessage("추가 요금을 찾을 수 없습니다.");
	}

	@Test
	@DisplayName("합산인데 결제를 지정하지 않으면 BusinessException이 난다")
	void mergeWithoutPaymentThrows() {
		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, true, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("합산할 결제를 선택해 주세요.");
	}

	@Test
	@DisplayName("합산하지 않는데 결제를 지정하면 BusinessException이 난다")
	void paymentWithoutMergeThrows() {
		Long paymentId = createPayment(reservationId);

		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, false, paymentId)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("합산하지 않는 추가 요금에는 결제를 지정할 수 없습니다.");
	}

	@Test
	@DisplayName("없는 결제에 합산하면 BusinessException이 난다")
	void mergeToMissingPaymentThrows() {
		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, true, 99999L)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("합산할 결제 내역을 찾을 수 없습니다.");
	}

	@Test
	@DisplayName("다른 예약의 결제에 합산하면 등록·수정 모두 BusinessException이 난다")
	void mergeToOtherReservationThrows() {
		Long otherPaymentId = createPayment(otherReservationId);
		AdditionalChargeResponse created = additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));

		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, true, otherPaymentId)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("같은 예약의 결제에만 합산할 수 있습니다.");
		assertThatThrownBy(() -> additionalChargeService.update(created.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), true, otherPaymentId, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("같은 예약의 결제에만 합산할 수 있습니다.");
	}

	@Test
	@DisplayName("결제 완료가 아닌 결제(FAILED·REFUND_REQUESTED)에는 합산할 수 없고, COMPLETED 에는 된다")
	void mergeOnlyToCompletedPayment() {
		Long paymentId = createPayment(reservationId);
		// FAILED 로 바꾸는 흐름이 아직 없어서 테스트에서 직접 넣습니다(TaxInvoiceServiceTest 와 같은 방식).
		ReflectionTestUtils.setField(paymentRepository.findById(paymentId).orElseThrow(), "paymentStatus", PaymentStatus.FAILED);

		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, true, paymentId)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("결제 완료 상태의 결제에만 합산할 수 있습니다.");

		Long refundingId = createPayment(reservationId);
		paymentRepository.findById(refundingId).orElseThrow().changeStatus(PaymentStatus.REFUND_REQUESTED);
		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, true, refundingId)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("결제 완료 상태의 결제에만 합산할 수 있습니다.");

		Long completedId = createPayment(reservationId);
		assertThat(additionalChargeService.create(mergeRequest(reservationId, true, completedId)).paymentId()).isEqualTo(completedId);
	}

	@Test
	@DisplayName("미정산 추가 요금이 있으면 체크아웃 전 확인에서 BusinessException이 나고, 모두 정산되면 통과한다")
	void checkoutBlockedWhileUnsettled() {
		AdditionalChargeResponse created = additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));

		assertThat(additionalChargeService.hasUnsettledCharges(reservationId)).isTrue();
		assertThatThrownBy(() -> additionalChargeService.checkAllSettled(reservationId))
				.isInstanceOf(BusinessException.class)
				.hasMessage("정산되지 않은 추가 요금이 있어 체크아웃할 수 없습니다. 추가 요금을 먼저 정산해 주세요.");

		additionalChargeService.update(created.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), false, null, true));

		assertThat(additionalChargeService.hasUnsettledCharges(reservationId)).isFalse();
		additionalChargeService.checkAllSettled(reservationId);
	}

	@Test
	@DisplayName("다른 예약의 미정산 추가 요금이나 추가 요금이 없는 예약은 체크아웃을 막지 않는다")
	void otherReservationDoesNotBlockCheckout() {
		additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR)); // 예약 1, 미정산

		assertThat(additionalChargeService.hasUnsettledCharges(otherReservationId)).isFalse();
		additionalChargeService.checkAllSettled(otherReservationId);
	}

	@Test
	@DisplayName("목록 응답에 예약 번호와 손님 이름이 함께 나온다")
	void listIncludesReservationInfo() {
		Reservation reservation = saveReservation("RCHG-0001", null);
		additionalChargeService.create(mergeRequest(reservation.getId(), false, null));

		AdditionalChargeResponse row = additionalChargeService.getList(0).content().get(0);
		assertThat(row.reservationCode()).isEqualTo("RCHG-0001");
		assertThat(row.guestName()).isEqualTo("추가요금손님");
	}

	@Test
	@DisplayName("취소·노쇼 예약에는 추가 요금을 등록할 수 없다")
	void closedReservationRejected() {
		for (ReservationStatus status : new ReservationStatus[] {ReservationStatus.CANCELLED, ReservationStatus.NOSHOW}) {
			Long reservationId = saveReservation("RCHG-" + status, status).getId();

			assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(reservationId, false, null)))
					.isInstanceOf(BusinessException.class)
					.hasMessage("취소되거나 노쇼 처리된 예약에는 추가 요금을 등록할 수 없습니다.");
		}
	}

	@Test
	@DisplayName("이미 걸린 추가 요금은 예약이 취소된 뒤에도 정산 처리할 수 있지만, 취소된 예약으로 옮길 수는 없다")
	void chargeOnCancelledReservationCanStillBeSettled() {
		Reservation reservation = saveReservation("RCHG-0002", null);
		AdditionalChargeResponse created = additionalChargeService.create(mergeRequest(reservation.getId(), false, null));
		reservation.changeStatus(ReservationStatus.CANCELLED);
		reservationRepository.flush();

		AdditionalChargeResponse settled = additionalChargeService.update(created.id(), new AdditionalChargeUpdateRequest(
				reservation.getId(), AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), false, null, true));
		assertThat(settled.isSettled()).isTrue();

		AdditionalChargeResponse other = additionalChargeService.create(createRequest(AdditionalChargeType.SERVICE));
		assertThatThrownBy(() -> additionalChargeService.update(other.id(), new AdditionalChargeUpdateRequest(
				reservation.getId(), AdditionalChargeType.SERVICE, "생수 2병", new BigDecimal("4000.00"), false, null, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("취소되거나 노쇼 처리된 예약에는 추가 요금을 등록할 수 없습니다.");
	}

	@Test
	@DisplayName("합산한 결제가 환불 요청·환불된 뒤에도 그 추가 요금은 정산 처리할 수 있지만, 새로 합산할 수는 없다")
	void mergedChargeCanBeSettledAfterPaymentRefund() {
		Long paymentId = createPayment(reservationId);
		AdditionalChargeResponse merged = additionalChargeService.create(mergeRequest(reservationId, true, paymentId));
		AdditionalChargeResponse separate = additionalChargeService.create(mergeRequest(reservationId, false, null));
		paymentService.requestRefund(paymentId);

		AdditionalChargeResponse settled = additionalChargeService.update(merged.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), true, paymentId, true));
		assertThat(settled.isSettled()).isTrue();
		assertThat(settled.paymentId()).isEqualTo(paymentId);

		assertThatThrownBy(() -> additionalChargeService.update(separate.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), true, paymentId, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("결제 완료 상태의 결제에만 합산할 수 있습니다.");

		// 정산된 추가 요금은 정산을 취소한 뒤 고칩니다(총괄 결정 2026-12-11). 결제가 환불된 뒤에도 취소·수정할 수 있습니다
		paymentService.refund(paymentId);
		AdditionalChargeResponse cancelled = additionalChargeService.update(merged.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), true, paymentId, false));
		assertThat(cancelled.isSettled()).isFalse();
		AdditionalChargeResponse edited = additionalChargeService.update(merged.id(), new AdditionalChargeUpdateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 3병", new BigDecimal("6000.00"), true, paymentId, true));
		assertThat(edited.description()).isEqualTo("생수 3병");
		assertThat(additionalChargeService.hasUnsettledCharges(reservationId)).isTrue(); // 별도 청구 1건은 아직 미정산
	}

	@Test
	@DisplayName("없는 예약으로 등록·수정하면 BusinessException이 나고, 추가 요금은 그대로다")
	void missingReservationThrows() {
		assertThatThrownBy(() -> additionalChargeService.create(mergeRequest(99999L, false, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("예약을 찾을 수 없습니다.");
		assertThat(additionalChargeRepository.count()).isZero();

		AdditionalChargeResponse created = additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));
		assertThatThrownBy(() -> additionalChargeService.update(created.id(), new AdditionalChargeUpdateRequest(
				99999L, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), false, null, null)))
				.isInstanceOf(BusinessException.class)
				.hasMessage("예약을 찾을 수 없습니다.");
		assertThat(additionalChargeService.getDetail(created.id()).reservationId()).isEqualTo(reservationId);
	}

	@Test
	@DisplayName("관리자 알림: 미정산 추가 요금으로 체크아웃이 막히면 관리자 알림 로그를 남긴다")
	void unsettledCheckoutLogsAlert(CapturedOutput output) {
		additionalChargeService.checkAllSettled(reservationId);
		assertThat(output.getOut()).doesNotContain("[관리자 알림] 미정산 추가 요금");

		additionalChargeService.create(createRequest(AdditionalChargeType.MINIBAR));
		assertThatThrownBy(() -> additionalChargeService.checkAllSettled(reservationId))
				.isInstanceOf(BusinessException.class);
		assertThat(output.getOut()).contains(
				"[관리자 알림] 미정산 추가 요금으로 체크아웃 보류: 예약 ID " + reservationId + ".");
	}

	/** 테스트용 예약을 저장합니다. status가 있으면 그 상태로 바꿉니다. */
	private Reservation saveReservation(String code, ReservationStatus status) {
		Long roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, code, "STANDARD", new BigDecimal("100000.00"), 2)).getId();
		Reservation reservation = Reservation.create(code, null, "추가요금손님", "010-0000-0000", roomId, null,
				LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), 1);
		if (status != null) {
			reservation.changeStatus(status);
		}
		return reservationRepository.saveAndFlush(reservation);
	}

	/** 테스트용 결제를 등록하고 ID를 돌려줍니다. */
	private Long createPayment(Long reservationId) {
		Long channelId = ChannelFixture.save(channelRepository, "10.00", true).getId();
		return paymentService.create(new PaymentCreateRequest(
				reservationId, channelId, "사전 결제", new BigDecimal("100000.00"), null)).id();
	}

	/** 합산 정보만 다른 테스트용 등록 요청. */
	private AdditionalChargeCreateRequest mergeRequest(Long reservationId, Boolean isMerged, Long paymentId) {
		return new AdditionalChargeCreateRequest(
				reservationId, AdditionalChargeType.MINIBAR, "생수 2병", new BigDecimal("4000.00"), isMerged, paymentId, null);
	}

	/** 테스트용 등록 요청. 예약·금액은 고정값, 합산·정산 여부는 비워서 기본값을 씁니다. */
	private AdditionalChargeCreateRequest createRequest(AdditionalChargeType chargeType) {
		return new AdditionalChargeCreateRequest(
				reservationId, chargeType, "생수 2병", new BigDecimal("4000.00"), null, null, null);
	}
}

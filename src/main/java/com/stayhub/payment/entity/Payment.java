package com.stayhub.payment.entity;

import com.stayhub.common.BaseEntity;
import com.stayhub.common.BusinessException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

/**
 * 결제/환불 (테이블 {@code payments}).
 *
 * <p><b>이 파일이 하는 일</b>
 * <br>사전 결제·현장 결제 내역과 환불 처리, 채널 수수료 및 실매출을 담습니다. (PAY-001, PAY-003)
 * {@code created_at} / {@code updated_at} 은 {@link BaseEntity} 를 상속해서 자동으로 채워집니다.
 *
 * <p>값을 바꾸는 방법은 아래 메서드뿐입니다.
 * <ul>
 *   <li>새로 만들 때 — {@link #create}</li>
 *   <li>고칠 때 — {@link #update} (상태·환불 값은 바꾸지 않음)</li>
 *   <li>상태 바꿀 때 — {@link #changeStatus} (허용 규칙은 {@link PaymentStatus#canChangeTo})</li>
 *   <li>환불 요청·완료·거절 — {@link #requestRefund}·{@link #refund}·{@link #rejectRefund} (안에서 {@link #changeStatus} 를 부름)</li>
 *   <li>중복 결제 환불 — {@link #refundDuplicate} (위 메서드를 차례로 불러 {@link #changeStatus}를 거침)</li>
 * </ul>
 * 삭제 기능은 없습니다.
 *
 * <p><b>필드명 규칙</b> — 자기 PK 는 {@code id}, 다른 테이블을 가리키는 값은 {@code xxxId}.
 * 예) {@code reservationId}(reservations), {@code channelId}(channels)
 */
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA 가 쓰는 빈 생성자. 직접 new 하지 말고 create() 를 쓰세요.
@Entity
@Table(name = "payments")
public class Payment extends BaseEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY) // AUTO_INCREMENT
	@Column(name = "payment_id")
	private Long id;

	/** 대상 예약 ID. reservations 테이블을 가리킵니다. {@code @ManyToOne} 을 쓰지 않고 값(Long)만 들고 있습니다. */
	@Column(name = "reservation_id", nullable = false)
	private Long reservationId;

	/** 예약 채널 ID. channels 테이블을 가리킵니다. */
	@Column(name = "channel_id", nullable = false)
	private Long channelId;

	/** 결제 수단. 사전 결제/현장 결제. 정의서에 코드값이 정해져 있지 않아 enum 이 아닌 문자열로 둡니다. */
	@Column(name = "payment_method", nullable = false, length = 20)
	private String paymentMethod;

	@Column(name = "payment_amount", nullable = false, precision = 10, scale = 2) // DECIMAL(10,2)
	private BigDecimal paymentAmount;

	/** 채널 수수료 금액. */
	@ColumnDefault("0") // 정의서의 "기본 0"
	@Column(name = "commission_amount", nullable = false, precision = 10, scale = 2) // DECIMAL(10,2)
	private BigDecimal commissionAmount;

	/** 실매출(순매출) = 결제 금액 - 수수료. */
	@ColumnDefault("0") // 정의서의 "기본 0"
	@Column(name = "net_revenue", nullable = false, precision = 10, scale = 2) // DECIMAL(10,2)
	private BigDecimal netRevenue;

	@Enumerated(EnumType.STRING)
	@ColumnDefault("'COMPLETED'") // 정의서의 기본값. 문자열이라 작은따옴표로 한 번 더 감쌉니다.
	@Column(name = "payment_status", nullable = false, columnDefinition = "VARCHAR(20)")
	private PaymentStatus paymentStatus;

	/** 환불 요청일. 환불 요청 전이면 null. */
	@Column(name = "refund_request_date")
	private LocalDate refundRequestDate;

	/** 환불 금액. 환불 전이면 null. */
	@Column(name = "refund_amount", precision = 10, scale = 2) // DECIMAL(10,2)
	private BigDecimal refundAmount;

	/** 적용된 환불 규정. 환불 전이면 null. */
	@Enumerated(EnumType.STRING)
	@Column(name = "refund_rule_applied", columnDefinition = "VARCHAR(20)")
	private PaymentRefundRule refundRuleApplied;

	/** 오류 내역. 결제 실패·중복 결제·규정 외 환불 요청 등. 없으면 null. */
	@Column(name = "error_note", length = 255)
	private String errorNote;

	/**
	 * 동시 변경을 막는 버전 번호(정책 40행). JPA 가 저장할 때마다 올립니다. 직접 바꾸지 않습니다.
	 * 두 담당자가 같은 결제의 환불을 거의 동시에 처리하면 나중 쪽은 ObjectOptimisticLockingFailureException(409)으로 실패합니다.
	 */
	@Version
	@Column(name = "version", nullable = false)
	private Long version;

	/**
	 * 새 결제를 만듭니다. 상태는 항상 COMPLETED 로 시작합니다.
	 *
	 * @param commissionAmount 비어 있으면 0
	 * @param netRevenue       비어 있으면 0
	 */
	public static Payment create(
			Long reservationId,
			Long channelId,
			String paymentMethod,
			BigDecimal paymentAmount,
			BigDecimal commissionAmount,
			BigDecimal netRevenue,
			String errorNote
	) {
		Payment payment = new Payment();
		payment.reservationId = reservationId;
		payment.channelId = channelId;
		payment.paymentMethod = paymentMethod;
		payment.paymentAmount = paymentAmount;
		payment.commissionAmount = defaultZero(commissionAmount);
		payment.netRevenue = defaultZero(netRevenue);
		payment.errorNote = errorNote;
		payment.paymentStatus = PaymentStatus.COMPLETED;
		return payment;
	}

	/** 내용을 고칩니다. paymentStatus 와 환불 관련 값(refund_*)은 여기서 바꾸지 않습니다. */
	public void update(
			Long reservationId,
			Long channelId,
			String paymentMethod,
			BigDecimal paymentAmount,
			BigDecimal commissionAmount,
			BigDecimal netRevenue,
			String errorNote
	) {
		this.reservationId = reservationId;
		this.channelId = channelId;
		this.paymentMethod = paymentMethod;
		this.paymentAmount = paymentAmount;
		this.commissionAmount = defaultZero(commissionAmount);
		this.netRevenue = defaultZero(netRevenue);
		this.errorNote = errorNote;
	}

	/**
	 * 결제 상태 변경. 허용되지 않는 변경이면 BusinessException.
	 *
	 * <p>C: 환불(PAY-001)은 이 메서드를 부르기 전후에 아래를 채우세요. 상태 변경과 같은 트랜잭션에서 처리합니다.
	 * <ul>
	 *   <li>REFUND_REQUESTED — refund_request_date 저장</li>
	 *   <li>REFUNDED · PARTIALLY_REFUNDED — 체크인 3일 전까지 전액, 이후 부분 환불 규정으로 refund_amount·refund_rule_applied 산출</li>
	 *   <li>환불 거절(REFUND_REQUESTED → COMPLETED) — 규정 외 요청이면 error_note 에 사유</li>
	 * </ul>
	 */
	public void changeStatus(PaymentStatus next) {
		if (!paymentStatus.canChangeTo(next)) {
			throw new BusinessException("결제 상태를 " + paymentStatus + "에서 " + next + "(으)로 바꿀 수 없습니다.");
		}
		this.paymentStatus = next;
	}

	/**
	 * 환불 요청 (PAY-001). COMPLETED → REFUND_REQUESTED, 요청일 저장.
	 * 거절됐던 결제를 다시 요청하면 요청일을 새로 바꾸고, 이전 거절 규정(NONE)은 지웁니다. 거절 사유(error_note)는 남겨 둡니다.
	 */
	public void requestRefund(LocalDate requestDate) {
		changeStatus(PaymentStatus.REFUND_REQUESTED);
		this.refundRequestDate = requestDate;
		this.refundRuleApplied = null;
	}

	/**
	 * 환불 완료 (PAY-001). REFUND_REQUESTED → 전액이면 REFUNDED, 부분이면 PARTIALLY_REFUNDED.
	 * 규정과 금액은 서비스가 계산해서 넘깁니다.
	 */
	public void refund(PaymentRefundRule rule, BigDecimal amount) {
		PaymentStatus next = switch (rule) {
			case FULL -> PaymentStatus.REFUNDED;
			case PARTIAL -> PaymentStatus.PARTIALLY_REFUNDED;
			case NONE -> throw new IllegalArgumentException("환불하지 않는 경우는 rejectRefund를 쓰세요.");
		};
		changeStatus(next);
		this.refundRuleApplied = rule;
		this.refundAmount = amount;
	}

	/** 환불 거절 (PAY-001). REFUND_REQUESTED → COMPLETED, 규정 NONE, 사유는 error_note 에. */
	public void rejectRefund(String reason) {
		changeStatus(PaymentStatus.COMPLETED);
		this.refundRuleApplied = PaymentRefundRule.NONE;
		this.errorNote = reason;
	}

	/**
	 * 중복 결제 환불 (PAY-001 예외 "중복 결제", 총괄 결정 2026-12-10). 환불 규정과 상관없이 전액 환불합니다.
	 *
	 * <p>결제 완료(COMPLETED)면 환불 요청(요청일 = {@code requestDate})을 먼저 거치고, 환불 요청(REFUND_REQUESTED)이면 바로 환불합니다.
	 * 두 경우 모두 {@link #changeStatus}로 바뀌므로 상태 규칙({@link PaymentStatus#canChangeTo})은 그대로입니다.
	 * 결과는 REFUNDED, 규정 FULL, 환불액 = 결제 금액이고, 중복 결제 내용은 error_note에 남깁니다.
	 * 그 밖의 상태면 {@link #changeStatus}가 BusinessException으로 반려합니다.
	 */
	public void refundDuplicate(LocalDate requestDate, String note) {
		if (paymentStatus == PaymentStatus.COMPLETED) {
			requestRefund(requestDate);
		}
		refund(PaymentRefundRule.FULL, paymentAmount);
		this.errorNote = note;
	}

	/** 정의서의 "기본 0" — 비어 있으면 0 을 넣습니다. */
	private static BigDecimal defaultZero(BigDecimal amount) {
		return amount == null ? BigDecimal.ZERO : amount;
	}
}

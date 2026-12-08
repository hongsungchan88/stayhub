package com.stayhub.payment;

import com.stayhub.common.PropertyScope;
import com.stayhub.reservation.entity.Reservation;
import com.stayhub.reservation.repository.ReservationRepository;
import com.stayhub.room.entity.Room;
import com.stayhub.room.repository.RoomRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 결제 테스트용 예약을 저장합니다.
 *
 * <p>결제·추가 요금은 서비스가 예약이 있는지 확인하므로(정책정의서 "테이블 참조(FK) 표현"), 테스트에도 실제 예약이 필요합니다.
 * 예약마다 객실을 하나씩 새로 만들어 날짜가 겹치지 않게 합니다. 객실·예약 번호 뒤에는 일련번호를 붙여 같은 code로 여러 번 불러도 겹치지 않습니다.
 */
final class ReservationFixture {

	private static final AtomicInteger SEQUENCE = new AtomicInteger();

	private ReservationFixture() {
	}

	/** 예약 번호가 {@code code}-일련번호이고 체크인이 2026-12-01인 1박 예약. 저장한 예약 ID를 돌려줍니다. */
	static Long save(RoomRepository roomRepository, ReservationRepository reservationRepository, String code) {
		String number = code + "-" + SEQUENCE.incrementAndGet();
		Long roomId = roomRepository.save(Room.create(
				PropertyScope.DEFAULT_PROPERTY_ID, number, "STANDARD", new BigDecimal("100000.00"), 2)).getId();
		return reservationRepository.saveAndFlush(Reservation.create(number, null, "결제테스트손님", "010-0000-0000", roomId, null,
				LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 2), 1)).getId();
	}
}

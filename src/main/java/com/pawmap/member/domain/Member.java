package com.pawmap.member.domain;

import java.time.Instant;
import java.util.Objects;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 회원 (애그리거트 루트).
 * <p>
 * 불변식
 * <ul>
 * <li>소셜 계정(제공자, 제공자 사용자 ID)은 회원마다 유일하다.</li>
 * <li>정지 시각은 {@link MemberStatus#SUSPENDED} 일 때만 있다.</li>
 * </ul>
 */
@Entity
@Table(name = "member")
public class Member {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Embedded
	private SocialAccount socialAccount;

	@Embedded
	private Nickname nickname;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 16)
	private MemberRole role;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 16)
	private MemberStatus status;

	@Column(name = "joined_at", nullable = false)
	private Instant joinedAt;

	@Column(name = "suspended_at")
	private Instant suspendedAt;

	protected Member() {
	}

	private Member(SocialAccount socialAccount, Nickname nickname, Instant joinedAt) {
		this.socialAccount = Objects.requireNonNull(socialAccount, "socialAccount");
		this.nickname = Objects.requireNonNull(nickname, "nickname");
		this.joinedAt = Objects.requireNonNull(joinedAt, "joinedAt");
		this.role = MemberRole.USER;
		this.status = MemberStatus.ACTIVE;
	}

	/**
	 * 소셜 계정으로 신규 가입한다. 일반 회원(USER)이며 활성 상태다.
	 */
	public static Member join(SocialAccount socialAccount, Nickname nickname, Instant now) {
		return new Member(socialAccount, nickname, now);
	}

	/**
	 * 회원을 정지한다. 이미 정지된 회원이면 그대로 둔다.
	 * @return 이번 호출로 정지되었으면 true (이때 {@link MemberSuspended} 를 알려야 한다)
	 */
	public boolean suspend(Instant now) {
		Objects.requireNonNull(now, "now");
		if (status == MemberStatus.SUSPENDED) {
			return false;
		}
		this.status = MemberStatus.SUSPENDED;
		this.suspendedAt = now;
		return true;
	}

	/**
	 * 로그인할 수 있는 회원인지. 정지된 회원은 로그인할 수 없다.
	 */
	public boolean canLogin() {
		return isActive();
	}

	public boolean isActive() {
		return status == MemberStatus.ACTIVE;
	}

	/**
	 * 저장된 뒤에만 호출할 수 있다.
	 */
	public MemberId id() {
		if (id == null) {
			throw new IllegalStateException("아직 저장되지 않은 회원입니다");
		}
		return new MemberId(id);
	}

	public SocialAccount socialAccount() {
		return socialAccount;
	}

	public Nickname nickname() {
		return nickname;
	}

	public MemberRole role() {
		return role;
	}

	public MemberStatus status() {
		return status;
	}

	public Instant joinedAt() {
		return joinedAt;
	}

}

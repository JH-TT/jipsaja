package kr.jipsaja.core;

/**
 * 정책대출 자격을 가르는 가구 조건. 세대주이고 세대원 모두 집이 없다고 본다.
 *
 * @param age             대출을 신청할 사람의 만 나이
 * @param children        미성년 자녀 수
 * @param newborn         최근 2년 안에 태어난 아이가 있는지
 * @param caresFamily     부모나 미성년 형제자매를 6개월 이상 함께 살며 부양하는지
 * @param applicantIncome 부부 소득 가운데 신청할 사람의 소득. 미혼이면 쓰지 않는다
 * @param netAssets       부부 합산 순자산
 */
public record Household(Status status, int age, int children, boolean newborn, boolean caresFamily,
                        long applicantIncome, long netAssets) {
    /** NEWLYWED는 혼인 7년 이내이거나 3개월 안에 결혼할 예정인 부부. */
    public enum Status { SINGLE, NEWLYWED, MARRIED }

    public Household {
        if (age < 0 || children < 0 || applicantIncome < 0) {
            throw new IllegalArgumentException("나이, 자녀 수, 소득은 0 이상이어야 합니다");
        }
        if (newborn) children = Math.max(children, 1);
    }

    boolean newlywed() {
        return status == Status.NEWLYWED;
    }

    boolean singleParent() {
        return status == Status.SINGLE && children > 0;
    }

    /** 디딤돌대출에서 나이와 집 크기를 따로 제한하는 미혼 단독세대주. */
    boolean alone() {
        return status == Status.SINGLE && children == 0 && !caresFamily;
    }
}

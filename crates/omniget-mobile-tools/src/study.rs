//! 学习工具（新增，给学生用）：闪卡的间隔重复（SM-2）、从「问题 - 答案」文本导入卡组、按卡组出选择题。

use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Card {
    pub front: String,
    pub back: String,
    #[serde(default = "ease0")]
    pub ease: f64,
    #[serde(default)]
    pub interval_days: u32,
    #[serde(default)]
    pub reps: u32,
    /// 下次复习的日期（Unix 天数）
    #[serde(default)]
    pub due_day: i64,
}

fn ease0() -> f64 {
    2.5
}

impl Card {
    pub fn new(front: impl Into<String>, back: impl Into<String>) -> Self {
        Self { front: front.into(), back: back.into(), ease: 2.5, interval_days: 0, reps: 0, due_day: 0 }
    }
}

/// SM-2：grade 0–5（0–2 = 忘了，3 = 吃力，4 = 记得，5 = 很轻松）
pub fn review(card: &Card, grade: u8, today: i64) -> Card {
    let q = grade.min(5) as f64;
    let mut c = card.clone();
    if grade < 3 {
        c.reps = 0;
        c.interval_days = 1;
    } else {
        c.interval_days = match c.reps {
            0 => 1,
            1 => 6,
            _ => (c.interval_days.max(1) as f64 * c.ease).round() as u32,
        };
        c.reps += 1;
    }
    c.ease = (c.ease + (0.1 - (5.0 - q) * (0.08 + (5.0 - q) * 0.02))).max(1.3);
    c.due_day = today + c.interval_days as i64;
    c
}

/// 每行一张：`问题 - 答案`、`问题;答案`、`问题<TAB>答案` 或 `问题 :: 答案`
pub fn import(text: &str) -> (Vec<Card>, usize) {
    let mut cards = Vec::new();
    let mut skipped = 0;
    for line in text.lines().map(str::trim).filter(|l| !l.is_empty() && !l.starts_with('#')) {
        let split = ["\t", " :: ", " - ", ";", " = "].iter().find_map(|sep| line.split_once(sep));
        match split {
            Some((f, b)) if !f.trim().is_empty() && !b.trim().is_empty() => cards.push(Card::new(f.trim(), b.trim())),
            _ => skipped += 1,
        }
    }
    (cards, skipped)
}

#[derive(Debug, Clone, PartialEq, Serialize)]
pub struct Question {
    pub prompt: String,
    pub choices: Vec<String>,
    pub answer: usize,
}

/// 用别的卡的答案当干扰项；seed 固定则题目固定（方便测试和「再来一次」）
pub fn quiz(cards: &[Card], count: usize, seed: u64) -> Vec<Question> {
    use rand::seq::SliceRandom;
    use rand::SeedableRng;
    let mut rng = rand::rngs::StdRng::seed_from_u64(seed);
    let mut order: Vec<usize> = (0..cards.len()).collect();
    order.shuffle(&mut rng);
    let mut answers: Vec<&str> = cards.iter().map(|c| c.back.as_str()).collect();
    answers.sort_unstable();
    answers.dedup();
    order
        .into_iter()
        .take(count)
        .map(|i| {
            let right = cards[i].back.as_str();
            let mut wrong: Vec<&str> = answers.iter().copied().filter(|a| *a != right).collect();
            wrong.shuffle(&mut rng);
            let mut choices: Vec<String> = wrong.into_iter().take(3).map(str::to_string).collect();
            choices.push(right.to_string());
            choices.shuffle(&mut rng);
            let answer = choices.iter().position(|c| c == right).unwrap_or(0);
            Question { prompt: cards[i].front.clone(), choices, answer }
        })
        .collect()
}

pub fn due(cards: &[Card], today: i64) -> Vec<usize> {
    let mut idx: Vec<usize> = (0..cards.len()).filter(|&i| cards[i].due_day <= today).collect();
    idx.sort_by_key(|&i| cards[i].due_day);
    idx
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn sm2_intervals_grow_and_reset() {
        let c = Card::new("a", "b");
        let c1 = review(&c, 4, 100);
        assert_eq!((c1.interval_days, c1.reps, c1.due_day), (1, 1, 101));
        let c2 = review(&c1, 4, 101);
        assert_eq!(c2.interval_days, 6);
        let c3 = review(&c2, 5, 107);
        assert_eq!(c3.interval_days, (6.0 * c3.ease - 6.0 * 0.1).round() as u32);
        let lapse = review(&c3, 1, 120);
        assert_eq!((lapse.interval_days, lapse.reps), (1, 0));
        assert!(lapse.ease < c3.ease);
        let mut hard = c.clone();
        for _ in 0..20 {
            hard = review(&hard, 0, 0);
        }
        assert!((hard.ease - 1.3).abs() < 1e-9);
    }

    #[test]
    fn imports_many_separators() {
        let (cards, skipped) = import("# deck\nibu kota - Jakarta\nH2O;air\nCPU\tprosesor\nphotosynthesis :: light to sugar\nbad line\n - empty");
        assert_eq!(cards.len(), 4);
        assert_eq!(skipped, 2);
        assert_eq!(cards[3].back, "light to sugar");
        assert_eq!(due(&cards, 0).len(), 4);
    }

    #[test]
    fn quiz_has_one_right_answer_and_is_repeatable() {
        let (cards, _) = import("1 - one\n2 - two\n3 - three\n4 - four\n5 - five");
        let q = quiz(&cards, 3, 7);
        assert_eq!(q, quiz(&cards, 3, 7));
        assert_eq!(q.len(), 3);
        for x in &q {
            assert_eq!(x.choices.len(), 4);
            let card = cards.iter().find(|c| c.front == x.prompt).unwrap();
            assert_eq!(x.choices[x.answer], card.back);
            let mut uniq = x.choices.clone();
            uniq.dedup();
            assert_eq!(uniq.len(), 4);
        }
        assert_eq!(quiz(&cards[..1], 5, 1)[0].choices.len(), 1);
    }
}

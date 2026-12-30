# Payroll

Once a month, one payslip per employee with a contract, from the contract, the attendance, the trips and the leaves. It doesn't calculate taxes (PPh 21) or social security (BPJS): add them as deductions.

## Words

- **Salary component**: an `allowance` or a `deduction` of one employee, calculated `monthly` (once), `per_day` (times the days clocked in) or `per_trip` (times the trips finished as crew).
- **Payroll**: all payslips of one month.

  ```
  draft ──approve──▶ approved ──pay──▶ paid
  ```

## Rules

- **PAY-01** The base salary is paid for the days under contract: salary × days ÷ days of the month, for each contract in the month.
- **PAY-02** Approved unpaid leave takes its share of that: base pay × unpaid days ÷ days under contract. Only the days inside the month count.
- **PAY-03** Components are quantity × amount, by their calculation. Those of the moment of calculating count.
- **PAY-04** Deductions stop at 0: nobody owes the company on a payslip. Unpaid leave goes first, then the others in the order they were added.
- **PAY-05** A draft can be calculated again or deleted. HR prepares it, an owner approves it; from then on it is fixed. Employees see their own payslips once approved.
- **PAY-06** There is one payroll per month, and not before the month starts.

Every amount is rounded half up to whole rupiah.

### An example

Joined 11 May (21 of 31 days) at 6,200,000; one day attended with 25,000 for meals; one day unpaid leave; a loan of 200,000:

| Line | Quantity × rate | Amount |
|---|---|---|
| Base salary | 21 of 31 days × 6,200,000 | 4,200,000 |
| Meals | 1 × 25,000 | 25,000 |
| Unpaid leave | 1 of 21 days | −200,000 |
| Loan | 1 × 200,000 | −200,000 |
| **Net pay** | | **3,825,000** |

`PayrollApiTest` runs exactly this.

## Routes

| Route | Who | What |
|---|---|---|
| `GET /v1/payrolls` | owner, hr | the newest month first |
| `POST /v1/payrolls` | owner, hr | `year`, `month`: calculates a draft |
| `GET /v1/payrolls/{id}` | owner, hr | with the total |
| `GET /v1/payrolls/{id}/payslips` | owner, hr | each with its lines |
| `POST /v1/payrolls/{id}/recalculate` | owner, hr | after a correction |
| `POST /v1/payrolls/{id}/approve` | owner | PAY-05 |
| `POST /v1/payrolls/{id}/pay` | owner, hr | the money was transferred |
| `DELETE /v1/payrolls/{id}` | owner, hr | a draft only |
| `GET /v1/payslips/mine` | everyone signed in | the last 24 |

## Where to look

`PayrollCalculator` has all the arithmetic and no database: start there. `PayrollService.writePayslips` collects what it needs with one query per table. Tables: `payrolls`, `payslips`. Tests: `PayrollCalculatorTest`, `PayrollApiTest`.

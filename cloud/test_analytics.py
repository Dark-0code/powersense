import unittest
from analytics import analyze

class AnalyticsTest(unittest.TestCase):
    def readings(self, amps=2, n=40):
        return [{"t": 1700000000000+i*1000, "a": amps} for i in range(n)]
    def test_constant(self):
        r=analyze({"recent":self.readings(),"voltage":230,"power_factor":.8,"tariff":100,"profiles":[{"name":"Test fan","amps":2}]})
        self.assertAlmostEqual(r["forecast"]["amps"],2)
        self.assertAlmostEqual(r["forecast"]["estimated_next_hour_kwh"],.368)
        self.assertEqual(r["appliance_candidates"][0]["name"],"Test fan")
        self.assertIsNone(r["tomorrow"])
    def test_short_and_gap(self):
        r=self.readings(n=40)
        r += [{"t":r[-1]["t"]+60000,"a":3}]
        self.assertIsNone(analyze({"recent":r})["forecast"])
    def test_history(self):
        bins=[{"t":1700000000000+i*3600000,"seconds":3600,"kwh":.12} for i in range(24)]
        self.assertAlmostEqual(analyze({"hourly":bins})["tomorrow"]["estimated_kwh"],2.88)
    def test_unknown(self):
        self.assertEqual(analyze({"recent":self.readings(),"profiles":[{"name":"Small load","amps":.1}]})["appliance_candidates"],[])
    def test_bad(self):
        for p in ({"recent":[{"t":1,"a":-1}]},{"recent":[{"t":1,"a":float("nan")}]},{"voltage":"230"},{"recent":[{"t":4,"a":1},{"t":3,"a":1}]}):
            with self.assertRaises(ValueError): analyze(p)

if __name__=="__main__": unittest.main()
